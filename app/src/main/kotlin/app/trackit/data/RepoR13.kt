package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.format.Rupees
import app.trackit.core.goals.GoalInfo
import app.trackit.core.goals.GoalMath
import app.trackit.core.goals.GoalUse
import app.trackit.core.goals.SpendPick
import app.trackit.core.model.AccountKind
import app.trackit.core.model.Money
import app.trackit.core.model.TxnSource
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import app.trackit.core.recurring.SkipWindows
import app.trackit.core.wealth.GoalPart
import app.trackit.core.wealth.PlaceClaims
import app.trackit.core.wealth.PlaceSplit
import app.trackit.core.wealth.Parts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

// Round 13 (R13-1 .. R13-4): a goal sets aside parts of several places (a bank, cash, any holding), each in rupees or
// as a share of its value. Every place splits into emergency money, goal parts and what is free, and the parts never
// count the same rupee twice. Regular set-asides are markers only; no money moves until a goal is Used, when holdings
// are redeemed into a bank and the spends that paid for it are linked by the owner.

private suspend fun <T> Repo.r13io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

/** One key per place: "a" + account id, "h" + holding id. */
fun placeKey(holding: Boolean, id: Long?): String = (if (holding) "h" else "a") + (id ?: 0)

fun lineSkipKey(lineId: Long) = "skip.gl.$lineId"

/** One goal's part in one place. [rupees] is what was set aside there in rupees; [part] adds the % of today's value. */
data class GoalPartView(val place: GoalPlace, val percentBp: Int?, val rupees: Money, val part: Money) {
    val key: String get() = placeKey(place.holding, place.id)
}

/** A place where more is set aside than it holds (R13-1f). */
data class OverPlace(val place: GoalPlace, val split: PlaceSplit, val goalNames: Map<Long, String>, val emergencyCap: Money?)

data class SourcePlan(val holding: Boolean, val id: Long, val percentBp: Int?, val amount: Money?) {
    val key: String get() = placeKey(holding, id)
}

data class GoalSave(val id: Long, val error: String? = null)

/** Goal parts in each place, for goals not yet used: the % of the place's value plus rupee amounts set aside there. */
fun Repo.goalClaimsNow(values: Map<String, Money?>): Map<String, Map<Long, Money>> {
    val open = db.goals().all().filter { it.usedAt == null }.map { it.id }.toHashSet()
    if (open.isEmpty()) return emptyMap()
    val rupees = HashMap<String, HashMap<Long, Long>>()
    for (s in db.goals().steps()) if (s.goalId in open && s.sourceId != null) {
        rupees.getOrPut(placeKey(s.holding, s.sourceId)) { HashMap() }.merge(s.goalId, s.amountPaise, Long::plus)
    }
    val pct = HashMap<String, HashMap<Long, Int>>()
    for (s in db.goals().sources()) if (s.goalId in open && s.percentBp != null) pct.getOrPut(placeKey(s.holding, s.sourceId)) { HashMap() }[s.goalId] = s.percentBp
    val out = HashMap<String, Map<Long, Money>>()
    for (k in rupees.keys + pct.keys) {
        val v = values[k] ?: Money.ZERO
        val ids = rupees[k].orEmpty().keys + pct[k].orEmpty().keys
        val m = ids.associateWith { id -> GoalPart(id, pct[k]?.get(id), Money(rupees[k]?.get(id) ?: 0L)).of(v) }.filterValues { it.paise > 0 }
        if (m.isNotEmpty()) out[k] = m
    }
    return out
}

/** Every place with its value and emergency settings, and the goal parts in each, read once. */
class PlaceBook(val raw: Map<String, EmergencySource>, val claims: Map<String, Map<Long, Money>>) {
    fun claimsAt(k: String): PlaceClaims {
        val s = raw[k]
        return PlaceClaims(s?.value ?: Money.ZERO, s?.on == true, s?.cap, claims[k].orEmpty())
    }
    /** The most [goalId] can have in a place; null when the place's value is not known. */
    fun roomFor(k: String, goalId: Long): Money? = raw[k]?.value?.let { Parts.roomForGoal(claimsAt(k), goalId) }
    fun partOf(k: String, goalId: Long): Money = claims[k]?.get(goalId) ?: Money.ZERO
    fun place(k: String): GoalPlace? = raw[k]?.let { GoalPlace(it.holding, it.id, it.name, it.type, it.value) }
    fun split(k: String): PlaceSplit = Parts.split(claimsAt(k))
}

fun Repo.placeBookNow(ledger: app.trackit.core.ledger.Ledger? = null): PlaceBook {
    val raw = emergencySourcesRawNow(ledger).associateBy { placeKey(it.holding, it.id) }
    return PlaceBook(raw, goalClaimsNow(raw.mapValues { it.value.value }))
}

/** Every bank account, the cash wallet and every holding a goal can sit in, with today's value. */
fun Repo.goalPlacesNow(): List<GoalPlace> = emergencySourcesRawNow().map { GoalPlace(it.holding, it.id, it.name, it.type, it.value) }

suspend fun Repo.goalPlaces(): List<GoalPlace> = r13io { goalPlacesNow() }

fun lineSchedule(l: GoalLineEntity, today: LocalDate): Schedule? {
    if (l.amountPaise <= 0) return null
    val start = l.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
    val unit = runCatching { Every.valueOf(l.unit) }.getOrDefault(Every.MONTH)
    return runCatching { Schedule(start = start, dayOfMonth = l.dayOfMonth, everyMonths = if (unit == Every.MONTH) maxOf(1, l.step) else 1, unit = unit, step = maxOf(1, l.step)) }.getOrNull()
}

/** About how much a line sets aside in a month, for the finish date of a goal with several lines. */
fun monthlyOf(l: GoalLineEntity): Money {
    val step = maxOf(1, l.step).toLong()
    val p = when (runCatching { Every.valueOf(l.unit) }.getOrDefault(Every.MONTH)) {
        Every.MONTH -> l.amountPaise / step
        Every.YEAR -> l.amountPaise / (12 * step)
        Every.WEEK -> l.amountPaise * 52 / (12 * step)
        Every.DAY -> l.amountPaise * 365 / (12 * step)
    }
    return Money(p)
}

private fun legacyLine(goalId: Long, g: GoalEntity) = GoalLineEntity(
    goalId = goalId, amountPaise = g.repeatPaise ?: 0, unit = g.unit, step = maxOf(1, g.step), dayOfMonth = g.dayOfMonth, startDate = g.startDate,
    holding = g.holding, sourceId = g.sourceId,
)

private fun GoalStepEntity.key() = placeKey(holding, sourceId)

fun Repo.goalsNow(): List<GoalView> {
    val today = clock.today()
    val book = placeBookNow()
    val goals = db.goals().all()
    val steps = db.goals().steps().groupBy { it.goalId }
    val sources = db.goals().sources().groupBy { it.goalId }
    val lines = db.goals().lines().groupBy { it.goalId }
    val txnIds = db.txns().all().map { it.id }.toHashSet()
    val spends = db.goals().spends().filter { it.txnId in txnIds }.groupBy({ it.goalId }, { it.txnId })
    data class Pre(val g: GoalEntity, val parts: List<GoalPartView>, val unplaced: Money, val saved: Money)
    val pre = goals.map { g ->
        val st = steps[g.id].orEmpty()
        val rupeeAt = st.filter { it.sourceId != null }.groupBy { it.key() }.mapValues { e -> e.value.sumOf { it.amountPaise } }
        val firstAt = st.filter { it.sourceId != null }.associateBy({ it.key() }, { it.holding to it.sourceId!! })
        val srcs = sources[g.id].orEmpty()
        val keys = (srcs.map { placeKey(it.holding, it.sourceId) } + rupeeAt.keys).distinct()
        val used = g.usedAt != null
        val parts = keys.map { k ->
            val src = srcs.firstOrNull { placeKey(it.holding, it.sourceId) == k }
            val (h, id) = src?.let { it.holding to it.sourceId } ?: firstAt[k]!!
            val place = book.place(k) ?: GoalPlace(h, id, "A removed account", "", null)
            GoalPartView(place, src?.percentBp, Money(rupeeAt[k] ?: 0L), if (used) Money.ZERO else book.partOf(k, g.id))
        }
        val unplaced = Money(st.filter { it.sourceId == null }.sumOf { it.amountPaise })
        val saved = if (used) Money(g.usedSavedPaise ?: 0L) else Money((parts.sumOf { it.part.paise } + unplaced.paise).coerceAtLeast(0))
        Pre(g, parts, unplaced, saved)
    }
    val infos = pre.map { p ->
        val g = p.g
        val ls = lines[g.id].orEmpty().filter { it.amountPaise > 0 }
        val (repeat, sched) = when {
            p.g.usedAt != null -> null to null
            ls.size == 1 -> Money(ls[0].amountPaise) to lineSchedule(ls[0], today)
            ls.size > 1 -> Money(ls.sumOf { monthlyOf(it).paise }) to runCatching { Schedule(start = today, dayOfMonth = ls[0].dayOfMonth) }.getOrNull()
            else -> null to null
        }
        GoalInfo(g.id, g.name, Money(g.targetPaise), p.saved, g.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, repeat, sched)
    }
    val gl = GoalMath.lines(infos, today).associateBy { it.info.id }
    return pre.map { p ->
        val g = p.g
        val primary = p.parts.firstOrNull()?.key ?: g.sourceId?.let { placeKey(g.holding, it) }
        val place = primary?.let { k -> p.parts.firstOrNull { it.key == k }?.place ?: book.place(k) }
        val room = if (g.usedAt != null) null else primary?.let { k -> book.roomFor(k, g.id)?.let { r -> Money((r.paise - book.partOf(k, g.id).paise).coerceAtLeast(0)) } }
        GoalView(g, p.saved, place, room, gl[g.id]!!, steps[g.id].orEmpty(), p.parts, lines[g.id].orEmpty(), p.unplaced, spends[g.id].orEmpty())
    }
}

suspend fun Repo.goals(): List<GoalView> = r13io { goalsNow() }

private fun Repo.stepsAt(goalId: Long, k: String): Long = db.goals().stepsOf(goalId).filter { it.sourceId != null && it.key() == k }.sumOf { it.amountPaise }
private fun Repo.unplacedOf(goalId: Long): Long = db.goals().stepsOf(goalId).filter { it.sourceId == null }.sumOf { it.amountPaise }
private fun Repo.hand(goalId: Long, amount: Long, holding: Boolean, sourceId: Long?) {
    if (amount != 0L) db.goals().addStep(GoalStepEntity(goalId = goalId, date = clock.today().toString(), amountPaise = amount, kind = "HAND", holding = holding, sourceId = sourceId))
}

private fun Repo.fixReached(goalId: Long) {
    val cur = db.goals().get(goalId) ?: return
    val v = goalsNow().firstOrNull { it.id == goalId } ?: return
    if (cur.reachedTold && v.saved.paise < cur.targetPaise) db.goals().update(cur.copy(reachedTold = false))
}

/** Adds a goal with [start] already set aside (no more than is free where it sits). Returns its id. */
suspend fun Repo.addGoal(g: GoalEntity, start: Money): Long = r13io {
    db.withTransaction {
        val id = db.goals().insert(g.copy(id = 0, createdAt = clock.nowMillis(), usedAt = null, usedSavedPaise = null))
        if (g.sourceId != null) db.goals().addSource(GoalSourceEntity(goalId = id, holding = g.holding, sourceId = g.sourceId))
        if ((g.repeatPaise ?: 0) > 0) db.goals().addLine(legacyLine(id, g))
        if (start.paise > 0) {
            val room = g.sourceId?.let { placeBookNow().roomFor(placeKey(g.holding, it), id) }
            val amount = if (room == null) start else GoalMath.fit(start, room)
            if (amount.paise > 0) db.goals().addStep(GoalStepEntity(goalId = id, date = clock.today().toString(), amountPaise = amount.paise, kind = "START", holding = g.holding, sourceId = g.sourceId))
        }
        id
    }
}

/**
 * Saves a goal's details from its single-place fields (the round 10 shape). A goal with one place or none moves its
 * amounts with the place; one set-aside line follows the repeat fields. [saved] sets the total by hand at its place.
 */
suspend fun Repo.updateGoal(g: GoalEntity, saved: Money?) = r13io {
    db.withTransaction {
        val old = db.goals().get(g.id) ?: return@withTransaction
        db.goals().update(g.copy(createdAt = old.createdAt, reachedTold = old.reachedTold, usedAt = old.usedAt, usedSavedPaise = old.usedSavedPaise))
        val srcs = db.goals().sourcesOf(g.id)
        if (srcs.size <= 1) {
            val s = srcs.firstOrNull()
            when {
                g.sourceId == null && s != null -> { db.goals().deleteSource(s.id); db.goals().moveSteps(g.id, s.holding, s.sourceId, false, null) }
                g.sourceId != null && s == null -> { db.goals().addSource(GoalSourceEntity(goalId = g.id, holding = g.holding, sourceId = g.sourceId)); db.goals().placeUnplaced(g.id, g.holding, g.sourceId) }
                g.sourceId != null && s != null && (s.holding != g.holding || s.sourceId != g.sourceId) -> {
                    db.goals().updateSource(s.copy(holding = g.holding, sourceId = g.sourceId))
                    db.goals().moveSteps(g.id, s.holding, s.sourceId, g.holding, g.sourceId)
                }
            }
        }
        val ls = db.goals().linesOf(g.id)
        if (ls.size <= 1) {
            val l = ls.firstOrNull()
            if ((g.repeatPaise ?: 0) > 0) {
                if (l == null) db.goals().addLine(legacyLine(g.id, g))
                else db.goals().updateLine(l.copy(amountPaise = g.repeatPaise!!, unit = g.unit, step = maxOf(1, g.step), dayOfMonth = g.dayOfMonth, startDate = g.startDate ?: l.startDate,
                    holding = if (l.fromSalary) l.holding else g.holding, sourceId = if (l.fromSalary) l.sourceId else g.sourceId))
            } else if (l != null) { db.goals().clearLine(l.id); db.goals().deleteLine(l.id) }
        }
        if (saved != null && old.usedAt == null) {
            val now = goalsNow().firstOrNull { it.id == g.id }?.saved?.paise ?: 0L
            var diff = saved.paise - now
            val k = g.sourceId?.let { placeKey(g.holding, it) }
            if (diff > 0 && k != null) placeBookNow().roomFor(k, g.id)?.let { r -> diff = minOf(diff, (r.paise - stepsAt(g.id, k)).coerceAtLeast(0)) }
            hand(g.id, diff, g.holding, g.sourceId)
        }
        fixReached(g.id)
    }
}

/** Sets aside more (or less, with a negative amount) by hand, in the goal's first place. */
suspend fun Repo.addToGoal(goalId: Long, amount: Money) = r13io {
    val g = db.goals().get(goalId) ?: return@r13io
    val s = db.goals().sourcesOf(goalId).firstOrNull()
    addToGoalAtNow(goalId, s?.holding ?: g.holding, s?.sourceId ?: g.sourceId, amount)
}

/** R13-1: more (or less) set aside in one place, never more than is free there and never below nothing. */
suspend fun Repo.addToGoalAt(goalId: Long, holding: Boolean, sourceId: Long?, amount: Money) = r13io { addToGoalAtNow(goalId, holding, sourceId, amount) }

private fun Repo.addToGoalAtNow(goalId: Long, holding: Boolean, sourceId: Long?, amount: Money) {
    val g = db.goals().get(goalId) ?: return
    if (g.usedAt != null) return
    var a = amount.paise
    if (sourceId == null) {
        if (a < 0) a = maxOf(a, -unplacedOf(goalId))
        hand(goalId, a, false, null); return
    }
    val k = placeKey(holding, sourceId)
    val book = placeBookNow()
    val part = book.partOf(k, goalId).paise
    if (a > 0) book.roomFor(k, goalId)?.let { r -> a = minOf(a, (r.paise - part).coerceAtLeast(0)) }
    if (a < 0) a = maxOf(a, -stepsAt(goalId, k).coerceAtLeast(0))
    hand(goalId, a, holding, sourceId)
}

/**
 * R13-1, R13-3: saves a goal with all its places and set-aside lines. A place in rupees sets exactly that much aside
 * there; a place in % follows its value. Nothing is saved when any place would hold more than it has free (R13-1e).
 */
suspend fun Repo.saveGoalFull(g: GoalEntity, sources: List<SourcePlan>, unplaced: Money?, lines: List<GoalLineEntity>): GoalSave = r13io {
    db.withTransaction {
        val book = placeBookNow()
        val gid0 = g.id
        val plans = sources.distinctBy { it.key }
        for (p in plans) {
            if (p.percentBp != null && (p.percentBp <= 0 || p.percentBp > 10_000)) return@withTransaction GoalSave(gid0, "A share must be more than 0% and at most 100%")
            val src = book.raw[p.key]
            val value = src?.value
            val repeats = if (gid0 > 0) db.goals().stepsOf(gid0).filter { it.sourceId != null && it.key() == p.key && it.kind == "REPEAT" }.sumOf { it.amountPaise } else 0L
            val want = if (p.percentBp != null) (value?.let { GoalPart(0, p.percentBp, Money(repeats)).of(it) } ?: Money(repeats)) else (p.amount ?: Money.ZERO)
            val room = book.roomFor(p.key, gid0) ?: continue
            if (want > room) return@withTransaction GoalSave(gid0, "Only ${Rupees.format(room)} is free in ${src?.name ?: "that place"} for this goal")
        }
        val first = plans.firstOrNull()
        val firstLine = lines.firstOrNull { it.amountPaise > 0 }
        val g2 = g.copy(
            holding = first?.holding ?: false, sourceId = first?.id,
            repeatPaise = firstLine?.amountPaise, unit = firstLine?.unit ?: g.unit, step = firstLine?.step ?: 1,
            dayOfMonth = firstLine?.dayOfMonth ?: g.dayOfMonth, startDate = firstLine?.startDate ?: g.startDate,
        )
        val gid = if (gid0 <= 0) db.goals().insert(g2.copy(id = 0, createdAt = clock.nowMillis(), usedAt = null, usedSavedPaise = null)) else {
            val old = db.goals().get(gid0) ?: return@withTransaction GoalSave(gid0, "This goal was deleted")
            db.goals().update(g2.copy(createdAt = old.createdAt, reachedTold = old.reachedTold, usedAt = old.usedAt, usedSavedPaise = old.usedSavedPaise))
            gid0
        }
        val used = db.goals().get(gid)?.usedAt != null
        // Places: removed ones let go of what they held; kept and new ones set exactly what was asked.
        val existing = db.goals().sourcesOf(gid)
        val keep = plans.map { it.key }.toSet()
        for (e in existing) if (placeKey(e.holding, e.sourceId) !in keep) {
            db.goals().deleteSource(e.id)
            if (!used) hand(gid, -stepsAt(gid, placeKey(e.holding, e.sourceId)), e.holding, e.sourceId)
        }
        // Amounts set aside in a place that is not one of its places any more (a line's place, say) are let go too.
        if (!used) for (k in db.goals().stepsOf(gid).filter { it.sourceId != null }.map { it.key() }.distinct()) if (k !in keep) {
            val s = db.goals().stepsOf(gid).first { it.sourceId != null && it.key() == k }
            hand(gid, -stepsAt(gid, k), s.holding, s.sourceId)
        }
        for (p in plans) {
            val e = existing.firstOrNull { placeKey(it.holding, it.sourceId) == p.key }
            if (e == null) db.goals().addSource(GoalSourceEntity(goalId = gid, holding = p.holding, sourceId = p.id, percentBp = p.percentBp))
            else if (e.percentBp != p.percentBp) db.goals().updateSource(e.copy(percentBp = p.percentBp))
            if (used) continue
            if (p.percentBp == null) hand(gid, (p.amount?.paise ?: 0L) - stepsAt(gid, p.key), p.holding, p.id)
            else {
                // A share follows the value; only regular set-asides add to it.
                val fixed = db.goals().stepsOf(gid).filter { it.sourceId != null && it.key() == p.key && it.kind != "REPEAT" }.sumOf { it.amountPaise }
                hand(gid, -fixed, p.holding, p.id)
            }
        }
        if (unplaced != null && !used) hand(gid, unplaced.paise - unplacedOf(gid), false, null)
        // Lines.
        val oldLines = db.goals().linesOf(gid)
        val keepIds = lines.filter { it.id > 0 }.map { it.id }.toSet()
        for (l in oldLines) if (l.id !in keepIds) { db.goals().clearLine(l.id); db.goals().deleteLine(l.id) }
        for (l in lines) {
            if (l.amountPaise <= 0) continue
            if (l.id > 0 && oldLines.any { it.id == l.id }) db.goals().updateLine(l.copy(goalId = gid))
            else db.goals().addLine(l.copy(id = 0, goalId = gid, startDate = l.startDate ?: clock.today().toString()))
        }
        fixReached(gid)
        GoalSave(gid)
    }
}

/** Deletes a goal, its places, lines and steps. No money moves: it stays where it is (R10-11b, R13-11). */
suspend fun Repo.deleteGoal(goalId: Long) = r13io {
    db.withTransaction {
        for (s in db.goals().spendsOf(goalId)) db.txns().get(s.txnId)?.let { if (it.goalCoverPaise != null) db.txns().update(it.copy(goalCoverPaise = null)) }
        for (l in db.goals().linesOf(goalId)) skipRemoveAll(lineSkipKey(l.id))
        db.goals().deleteSpendsOf(goalId)
        db.goals().deleteSteps(goalId)
        db.goals().deleteSourcesOf(goalId)
        db.goals().deleteLinesOf(goalId)
        db.goals().delete(goalId)
    }
}

private fun Repo.skipRemoveAll(key: String) { db.settings().remove(key) }

fun Repo.skippedLine(lineId: Long, d: LocalDate): Boolean = SkipWindows.skipped(skipsNow(lineSkipKey(lineId)), d)

/**
 * R13-3: each set-aside line posts on its due dates, once each: from salary it lands in the salary account, else in
 * its own place. A skip window on the goal or on the line posts nothing. Never more than the target or than is free.
 */
fun Repo.postDueGoalsNow(): Int {
    val today = clock.today()
    var n = 0
    val raw = emergencySourcesRawNow().associateBy { placeKey(it.holding, it.id) }
    val values = raw.mapValues { it.value.value }
    val salary = salaryAccountNow()
    for (g in db.goals().all()) {
        if (g.usedAt != null) continue
        for (l in db.goals().linesOf(g.id)) {
            val s = lineSchedule(l, today) ?: continue
            val done = db.goals().stepsOf(g.id).filter { it.lineId == l.id }.mapNotNull { it.due }.toHashSet()
            for (due in Recurrence.dueDates(s, s.start, today)) {
                if (due.toString() in done) continue
                if (skippedGoal(g.id, due) || skippedLine(l.id, due)) continue
                val (h, sid) = if (l.fromSalary) false to salary else l.holding to l.sourceId
                val claims = goalClaimsNow(values)
                val saved = claims.values.sumOf { it[g.id]?.paise ?: 0L } + unplacedOf(g.id)
                val want = Money(minOf(l.amountPaise, (g.targetPaise - saved).coerceAtLeast(0)))
                val k = sid?.let { placeKey(h, it) }
                val v = k?.let { values[it] }
                val amount = if (k != null && v != null) {
                    val src = raw[k]
                    val room = Parts.roomForGoal(PlaceClaims(v, src?.on == true, src?.cap, claims[k].orEmpty()), g.id).paise - (claims[k]?.get(g.id)?.paise ?: 0L)
                    GoalMath.fit(want, Money(room.coerceAtLeast(0)))
                } else want
                db.goals().addStep(GoalStepEntity(goalId = g.id, date = due.toString(), amountPaise = amount.paise, kind = "REPEAT", due = due.toString(), holding = h, sourceId = sid, lineId = l.id))
                if (amount.paise > 0) n++
            }
        }
    }
    return n
}

// ---------- over value (R13-1f) ----------

/** Places where emergency money and goals set aside more than the place holds. Nothing is cut by itself. */
fun Repo.overPlacesNow(): List<OverPlace> {
    val book = placeBookNow()
    val names = db.goals().all().associate { it.id to it.name }
    return book.raw.keys.mapNotNull { k ->
        // A bank with no balance set can't be judged short; it is asked for its balance instead.
        if (book.raw[k]?.value == null) return@mapNotNull null
        val sp = book.split(k)
        if (sp.over.paise <= 0) null else OverPlace(book.place(k)!!, sp, sp.goals.keys.associateWith { names[it] ?: "Goal" }, book.raw[k]?.cap)
    }
}

suspend fun Repo.overPlaces(): List<OverPlace> = r13io { overPlacesNow() }

/** Lowers one goal's part in a place by [by]: rupee amounts first, then its share. */
suspend fun Repo.lowerGoalAt(goalId: Long, holding: Boolean, sourceId: Long, by: Money) = r13io {
    db.withTransaction {
        val k = placeKey(holding, sourceId)
        val rupees = stepsAt(goalId, k).coerceAtLeast(0)
        val fromRupees = minOf(rupees, by.paise)
        hand(goalId, -fromRupees, holding, sourceId)
        val rest = by.paise - fromRupees
        if (rest > 0) {
            val src = db.goals().sourcesOf(goalId).firstOrNull { placeKey(it.holding, it.sourceId) == k && it.percentBp != null } ?: return@withTransaction
            val value = placeBookNow().raw[k]?.value ?: return@withTransaction
            val pctPart = value.percentBp(src.percentBp!!).paise
            val left = (pctPart - rest).coerceAtLeast(0)
            val bp = if (value.paise <= 0) 0 else (left * 10_000 / value.paise).toInt()
            if (bp <= 0) db.goals().updateSource(src.copy(percentBp = null)) else db.goals().updateSource(src.copy(percentBp = bp))
        }
        fixReached(goalId)
    }
}

// ---------- Used (R13-4) ----------

/** R13-4a: spends from the last 30 days, the one closest to the goal's target first. */
suspend fun Repo.spendsForGoal(goalId: Long): List<TxnEntity> = r13io {
    val g = db.goals().get(goalId) ?: return@r13io emptyList()
    val now = clock.nowMillis()
    val taken = db.goals().spends().filter { it.goalId != goalId }.map { it.txnId }.toHashSet()
    val txns = db.txns().all().filter { it.type == TxnType.EXPENSE && it.id !in taken }
    val byId = txns.associateBy { it.id }
    GoalUse.candidates(txns.map { SpendPick(it.id, Money(it.amountPaise), it.atMillis, it.payee) }, Money(g.targetPaise), now).mapNotNull { byId[it.id] }
}

/** The bank a used goal's money goes to when nobody picked one: the spend's own bank, else the salary account, else the first bank. */
private fun Repo.defaultBank(txn: TxnEntity?): Long? {
    val banks = goalBanksNow()
    fun bank(id: Long?) = banks.firstOrNull { it.id == id }?.id
    return bank(txn?.accountId) ?: bank(salaryAccountNow()) ?: banks.firstOrNull()?.id
}

/** Holdings a goal would redeem when used, with the amounts. */
suspend fun Repo.goalRedeems(goalId: Long): List<GoalPartView> = r13io {
    goalsNow().firstOrNull { it.id == goalId }?.parts.orEmpty().filter { it.place.holding && it.part.paise > 0 }
}

/**
 * R13-4: marks a goal Used. Its parts in bank accounts and cash stay where they are: the linked spend takes the money
 * out (R13-4e). Its parts in holdings are redeemed into [bankId]: the holding goes down and the bank goes up by the same
 * amount, so net worth does not move (R13-4f). Then the spends are linked, and each is counted outside the monthly plan
 * up to what was set aside (R13-4g..i). With no spend yet the goal waits for one (R13-4d).
 */
suspend fun Repo.markGoalUsed(goalId: Long, bankId: Long?, txnIds: List<Long>): String? = r13io { db.withTransaction { markUsedNow(goalId, bankId, txnIds) } }

private fun Repo.markUsedNow(goalId: Long, bankId: Long?, txnIds: List<Long>): String? {
    val g = db.goals().get(goalId) ?: return "This goal was deleted"
    if (g.usedAt == null) {
        val v = goalsNow().firstOrNull { it.id == goalId } ?: return "This goal was deleted"
        val redeem = v.parts.filter { it.place.holding && it.part.paise > 0 }
        if (redeem.isNotEmpty()) {
            val bank = bankId ?: defaultBank(txnIds.firstOrNull()?.let { db.txns().get(it) }) ?: return "Pick the bank the money goes into"
            // A bank with no balance set is not in net worth, so money moved into it would look lost.
            if (goalBanksNow().none { it.id == bank }) return "Set this bank's balance first, so the money moved into it is counted"
            val now = clock.nowMillis()
            val today = clock.today().toString()
            for (p in redeem) {
                val h = db.wealth().holding(p.place.id) ?: continue
                val last = db.wealth().valuesFor(h.id).maxByOrNull { it.date }
                val sameDay = last?.date == today
                // Never more than the holding holds, even when its value fell below what was set aside (R13-1f).
                val take = minOf(p.part.paise, maxOf(0L, last?.valuePaise ?: 0L))
                if (take <= 0L) continue
                val value = (last?.valuePaise ?: 0L) - take
                db.wealth().putValue(HoldingValueEntity(h.id, today, value, (if (sameDay) last!!.addedPaise else 0L) - take))
                db.txns().insert(TxnEntity(
                    type = TxnType.TRANSFER, amountPaise = take, atMillis = now, payee = "From ${h.name} for ${g.name}",
                    accountId = null, toAccountId = bank, note = "Taken out for the goal ${g.name}", countsInCap = false,
                    source = TxnSource.RECURRING, createdAt = now, updatedAt = now,
                ))
            }
        }
        db.goals().update(g.copy(usedAt = clock.nowMillis(), usedSavedPaise = v.saved.paise))
    }
    for (t in txnIds) {
        if (db.txns().get(t) == null) continue
        for (o in db.goals().spendOfTxn(t)) if (o.goalId != goalId) { db.goals().unlink(o.goalId, t); recomputeCoversNow(o.goalId) }
        db.goals().link(GoalSpendEntity(goalId, t))
    }
    recomputeCoversNow(goalId)
    return null
}

/** R13-4g, R13-4i: what of each linked spend is goal spending, kept out of the plan; the rest is normal spending. */
fun Repo.recomputeCoversNow(goalId: Long) {
    val g = db.goals().get(goalId) ?: return
    val linked = db.goals().spendsOf(goalId).mapNotNull { db.txns().get(it.txnId) }
    val covers = GoalUse.covers(Money(g.usedSavedPaise ?: 0L), linked.map { SpendPick(it.id, Money(it.amountPaise), it.atMillis, it.payee) })
    for (t in linked) {
        val c = covers[t.id]?.paise?.takeIf { it > 0 }
        if (t.goalCoverPaise != c) db.txns().update(t.copy(goalCoverPaise = c))
    }
}

/** R13-4b: "Counts toward a goal" on a spend. A goal not used yet is marked Used with it. */
suspend fun Repo.linkSpend(txnId: Long, goalId: Long, bankId: Long? = null): String? = r13io {
    db.withTransaction { markUsedNow(goalId, bankId ?: defaultBank(db.txns().get(txnId)), listOf(txnId)) }
}

suspend fun Repo.unlinkSpend(txnId: Long) = r13io {
    db.withTransaction {
        val goals = db.goals().spendOfTxn(txnId).map { it.goalId }
        db.goals().unlinkTxn(txnId)
        db.txns().get(txnId)?.let { if (it.goalCoverPaise != null) db.txns().update(it.copy(goalCoverPaise = null)) }
        goals.forEach { recomputeCoversNow(it) }
    }
}

suspend fun Repo.goalOfSpend(txnId: Long): GoalEntity? = r13io { db.goals().spendOfTxn(txnId).firstOrNull()?.let { db.goals().get(it.goalId) } }

/**
 * R13-4c: a goal to ask about for a new spend: open or waiting, its target within 20% of the spend, and this spend not
 * linked or asked about before. The closest goal wins. Asking never links anything.
 */
fun Repo.goalToAskNow(txnId: Long): GoalEntity? {
    val t = db.txns().get(txnId) ?: return null
    if (t.type != TxnType.EXPENSE || db.goals().spendOfTxn(txnId).isNotEmpty()) return null
    if (askedOf(db.settings().get(ASKED)).contains(txnId)) return null
    val linked = db.goals().spends().map { it.goalId }.toHashSet()
    return db.goals().all().filter { (it.usedAt == null || it.id !in linked) && GoalUse.near(Money(t.amountPaise), Money(it.targetPaise)) }
        .minByOrNull { kotlin.math.abs(it.targetPaise - t.amountPaise) }
}

fun Repo.markAskedNow(txnId: Long) {
    val list = (askedOf(db.settings().get(ASKED)) + txnId).takeLast(200)
    db.settings().put(SettingEntity(ASKED, list.joinToString(",")))
}

private const val ASKED = "goal.asked"
private fun askedOf(s: String?): List<Long> = s.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }

/** What a spend counts in the monthly plan: its amount less what a used goal paid for (R13-4g). */
val TxnEntity.planPaise: Long get() = (amountPaise - (goalCoverPaise ?: 0L)).coerceAtLeast(0)

// ---------- expected return (R13-6) ----------

suspend fun Repo.setExpectedReturn(holdingId: Long, bp: Int?) = r13io {
    db.wealth().holding(holdingId)?.let { db.wealth().updateHolding(it.copy(expectBp = bp)) }
}

// ---------- for the goal screens ----------

/** Everything the goal form needs, read once: its places with the most this goal can have in each, and its lines. */
data class GoalEditData(
    val goal: GoalEntity?, val saved: Money, val places: List<GoalPlace>, val parts: List<GoalPartView>, val lines: List<GoalLineEntity>,
    val unplaced: Money, val rooms: Map<String, Money?>, val salaryName: String?, val alert: Boolean,
)

suspend fun Repo.goalEditData(goalId: Long): GoalEditData = r13io {
    val v = if (goalId > 0) goalsNow().firstOrNull { it.id == goalId } else null
    val book = placeBookNow()
    val places = book.raw.keys.mapNotNull { book.place(it) }
    val salary = salaryAccountNow()?.let { id -> db.accounts().get(id)?.name }
    GoalEditData(
        v?.goal, v?.saved ?: Money.ZERO, places, v?.parts.orEmpty(), v?.lines.orEmpty(), v?.unplaced ?: Money.ZERO,
        book.raw.keys.associateWith { book.roomFor(it, goalId) }, salary,
        if (goalId > 0) goalAlertOnNow(goalId) else true,
    )
}

/** Bank accounts and wallets a used goal's money can go into. */
suspend fun Repo.goalBanks(): List<AccountEntity> = r13io { goalBanksNow() }

/** Banks a used goal's money can go into: only ones whose balance is known and counted, so net worth stays the same. */
fun Repo.goalBanksNow(): List<AccountEntity> =
    db.accounts().all().filter { !it.archived && (it.kind == AccountKind.BANK || it.kind == AccountKind.WALLET) && it.balancePaise != null && it.includeInNetWorth }

suspend fun Repo.txnsByIds(ids: List<Long>): List<TxnEntity> = r13io { ids.mapNotNull { db.txns().get(it) } }

/** R13-4c: the goal to ask about for this spend, marking the spend as asked so the question comes once. */
suspend fun Repo.goalToAsk(txnId: Long): GoalEntity? = r13io { goalToAskNow(txnId)?.also { markAskedNow(txnId) } }
