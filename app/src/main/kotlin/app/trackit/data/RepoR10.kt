package app.trackit.data

import androidx.room.withTransaction
import app.trackit.core.goals.GoalInfo
import app.trackit.core.goals.GoalLine
import app.trackit.core.goals.GoalMath
import app.trackit.core.model.Money
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import app.trackit.core.wealth.EmergencyPart
import app.trackit.core.wealth.EmergencyPlan
import app.trackit.core.wealth.Purpose
import app.trackit.core.wealth.Purposes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth

/**
 * Round 10: emergency money as need against have, with purposes and how soon it can be used (R10-1..R10-5), and goals
 * that set aside money already held (R10-6..R10-11).
 */
private suspend fun <T> Repo.r10io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

// ---------- emergency purposes and plan (R10-1..R10-4) ----------

/** The purposes behind the emergency target. Before round 10 there were none: the old target becomes one purpose. */
fun purposesOf(settings: Map<String, String>): List<Purpose> =
    Purposes.decode(settings[Settings.EMERGENCY_PURPOSES]) ?: Purposes.fromOld(
        settings[Settings.EMERGENCY_MONTHS]?.toIntOrNull() ?: 6,
        settings[Settings.EMERGENCY_TARGET]?.toLongOrNull()?.takeIf { it > 0 }?.let(::Money),
    )

/** The target from the purposes, when the owner has set purposes; null keeps the round 7 target. */
fun purposeTarget(settings: Map<String, String>, monthly: Money): Money? =
    Purposes.decode(settings[Settings.EMERGENCY_PURPOSES])?.let { Purposes.total(it, monthly) }

/** Saves the purposes; the target is their sum from now on (R10-3, R10-4). */
suspend fun Repo.setPurposes(list: List<Purpose>) = r10io {
    db.settings().put(SettingEntity(Settings.EMERGENCY_PURPOSES, Purposes.encode(list)))
}

fun Repo.emergencyPlanNow(settings: Map<String, String>): EmergencyPlan {
    val e = emergencyNow(settings)
    val parts = emergencySourcesNow().filter { it.on && it.counted.paise > 0 }.map { EmergencyPart(it.name, it.counted, it.reach) }
    return EmergencyPlan.of(parts, purposesOf(settings), e.monthly)
}

suspend fun Repo.emergencyPlan(): EmergencyPlan = r10io { emergencyPlanNow(db.settings().all().associate { it.key to it.value }) }

// ---------- goals (R10-6..R10-11) ----------

/** Where a goal's money sits, as a choice on screen. */
data class GoalPlace(val holding: Boolean, val id: Long, val name: String, val type: String, val value: Money?)

/** A goal as shown: what it has set aside, where, and its progress. */
data class GoalView(
    val goal: GoalEntity,
    val saved: Money,
    val place: GoalPlace?,
    /** What else is still free in the same place. */
    val room: Money?,
    val line: GoalLine,
    val steps: List<GoalStepEntity>,
) {
    val id: Long get() = goal.id
}

fun goalSchedule(g: GoalEntity, today: LocalDate): Schedule? {
    if (g.repeatPaise == null || g.repeatPaise <= 0) return null
    val start = g.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
    val unit = runCatching { Every.valueOf(g.unit) }.getOrDefault(Every.MONTH)
    return Schedule(start = start, dayOfMonth = g.dayOfMonth, everyMonths = if (unit == Every.MONTH) maxOf(1, g.step) else 1, unit = unit, step = maxOf(1, g.step))
}

/** Every bank account, the cash wallet and every holding a goal can sit in, with today's value. */
fun Repo.goalPlacesNow(): List<GoalPlace> = emergencySourcesNow().map { GoalPlace(it.holding, it.id, it.name, it.type, it.value) }

suspend fun Repo.goalPlaces(): List<GoalPlace> = r10io { goalPlacesNow() }

private fun key(holding: Boolean, id: Long?) = (if (holding) "h" else "a") + (id ?: 0)

fun Repo.goalsNow(): List<GoalView> {
    val today = clock.today()
    val goals = db.goals().all()
    val steps = db.goals().steps().groupBy { it.goalId }
    val places = goalPlacesNow().associateBy { key(it.holding, it.id) }
    val saved = goals.associate { g -> g.id to Money(steps[g.id].orEmpty().sumOf { it.amountPaise }.coerceAtLeast(0)) }
    val usedIn = HashMap<String, Long>()
    for (g in goals) if (g.sourceId != null) usedIn.merge(key(g.holding, g.sourceId), saved[g.id]!!.paise, Long::plus)
    val infos = goals.map { g ->
        GoalInfo(g.id, g.name, Money(g.targetPaise), saved[g.id]!!, g.targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, g.repeatPaise?.let(::Money), goalSchedule(g, today))
    }
    val lines = GoalMath.lines(infos, today).associateBy { it.info.id }
    return goals.map { g ->
        val place = g.sourceId?.let { places[key(g.holding, it)] }
        val room = place?.value?.let { v -> GoalMath.room(v, Money(usedIn[key(g.holding, g.sourceId)] ?: 0L)) }
        GoalView(g, saved[g.id]!!, place, room, lines[g.id]!!, steps[g.id].orEmpty())
    }
}

suspend fun Repo.goals(): List<GoalView> = r10io { goalsNow() }

/** What is still free in a place for a goal: its value less what other goals there set aside (R10-6b). */
private fun Repo.roomFor(holding: Boolean, sourceId: Long?, exceptGoal: Long?): Money? {
    if (sourceId == null) return null
    val value = goalPlacesNow().firstOrNull { it.holding == holding && it.id == sourceId }?.value ?: return null
    val steps = db.goals().steps().groupBy { it.goalId }
    val used = db.goals().all().filter { it.id != exceptGoal && it.holding == holding && it.sourceId == sourceId }
        .sumOf { g -> steps[g.id].orEmpty().sumOf { it.amountPaise }.coerceAtLeast(0) }
    return GoalMath.room(value, Money(used))
}

/** Adds a goal with [start] already set aside (no more than is free where it sits). Returns its id. */
suspend fun Repo.addGoal(g: GoalEntity, start: Money): Long = r10io {
    db.withTransaction {
        val id = db.goals().insert(g.copy(id = 0, createdAt = clock.nowMillis()))
        val room = roomFor(g.holding, g.sourceId, id)
        val amount = if (room == null) start else GoalMath.fit(start, room)
        if (amount.paise > 0) db.goals().addStep(GoalStepEntity(goalId = id, date = clock.today().toString(), amountPaise = amount.paise, kind = "START"))
        id
    }
}

/**
 * Saves every detail of a goal (R10-11a). When [saved] differs from what is set aside now, the difference is one step
 * by hand; more is capped at what is free where it sits.
 */
suspend fun Repo.updateGoal(g: GoalEntity, saved: Money?) = r10io {
    db.withTransaction {
        val old = db.goals().get(g.id) ?: return@withTransaction
        db.goals().update(g.copy(createdAt = old.createdAt, reachedTold = old.reachedTold))
        if (saved != null) {
            val now = db.goals().stepsOf(g.id).sumOf { it.amountPaise }
            var diff = saved.paise - now
            if (diff > 0) roomFor(g.holding, g.sourceId, g.id)?.let { r -> diff = minOf(diff, (r.paise - now).coerceAtLeast(0)) }
            if (diff != 0L) db.goals().addStep(GoalStepEntity(goalId = g.id, date = clock.today().toString(), amountPaise = diff, kind = "HAND"))
        }
        val total = db.goals().stepsOf(g.id).sumOf { it.amountPaise }
        db.goals().get(g.id)?.let { cur -> if (cur.reachedTold && total < cur.targetPaise) db.goals().update(cur.copy(reachedTold = false)) }
    }
}

/** Sets aside more (or less, with a negative amount) by hand. */
suspend fun Repo.addToGoal(goalId: Long, amount: Money) = r10io {
    val g = db.goals().get(goalId) ?: return@r10io
    val now = db.goals().stepsOf(goalId).sumOf { it.amountPaise }
    var a = amount.paise
    if (a > 0) roomFor(g.holding, g.sourceId, g.id)?.let { r -> a = minOf(a, (r.paise - now).coerceAtLeast(0)) }
    if (a < 0) a = maxOf(a, -now)
    if (a != 0L) db.goals().addStep(GoalStepEntity(goalId = goalId, date = clock.today().toString(), amountPaise = a, kind = "HAND"))
}

/** Deletes a goal and its steps. No money moves: it stays where it is (R10-11b). */
suspend fun Repo.deleteGoal(goalId: Long) = r10io {
    db.withTransaction {
        db.goals().deleteSteps(goalId)
        db.goals().delete(goalId)
    }
}

/** R10-7b: each goal's repeating amount is set aside on its due dates, once each, no more than is free. */
fun Repo.postDueGoalsNow(): Int {
    val today = clock.today()
    var n = 0
    for (g in db.goals().all()) {
        val s = goalSchedule(g, today) ?: continue
        val done = db.goals().stepsOf(g.id).mapNotNull { it.due }.toHashSet()
        for (due in Recurrence.dueDates(s, s.start, today)) {
            if (due.toString() in done) continue
            // R11-9b: an instalment inside a skip window posts nothing; the next one after the window posts as usual.
            if (skippedGoal(g.id, due)) continue
            val now = db.goals().stepsOf(g.id).sumOf { it.amountPaise }
            // A goal that has reached its target stops taking more.
            val want = Money(minOf(g.repeatPaise!!, (g.targetPaise - now).coerceAtLeast(0)))
            val room = roomFor(g.holding, g.sourceId, g.id)?.let { r -> Money((r.paise - now).coerceAtLeast(0)) }
            val amount = if (room == null) want else GoalMath.fit(want, room)
            db.goals().addStep(GoalStepEntity(goalId = g.id, date = due.toString(), amountPaise = amount.paise, kind = "REPEAT", due = due.toString()))
            if (amount.paise > 0) n++
        }
    }
    return n
}

suspend fun Repo.postDueGoals(): Int = r10io { db.withTransaction { postDueGoalsNow() } }

/**
 * R10-9a: goals that have just reached their target, each told once. A goal that drops below its target again can be
 * told again later.
 */
suspend fun Repo.takeReachedGoals(): List<GoalView> = r10io {
    db.withTransaction {
        val out = ArrayList<GoalView>()
        for (v in goalsNow()) {
            val target = Money(v.goal.targetPaise)
            if (GoalMath.shouldTell(v.saved, target, v.goal.reachedTold)) {
                db.goals().update(v.goal.copy(reachedTold = true)); out += v
            } else if (v.goal.reachedTold && v.saved < target) db.goals().update(v.goal.copy(reachedTold = false))
        }
        out
    }
}

/** The day of the month a goal's reminder comes: the day the owner set, else its repeat day, else the 1st. */
fun remindDayOf(g: GoalEntity): Int = g.remindDay ?: g.dayOfMonth.takeIf { g.repeatPaise != null } ?: 1

/**
 * R10-9b: goals whose monthly reminder is due today or was due earlier this month and has not gone yet. Reminders can
 * be turned off per goal; a reached goal gets none.
 */
suspend fun Repo.takeGoalReminders(): List<GoalView> = r10io {
    val today = clock.today()
    val ym = YearMonth.from(today)
    val sent = parseReminded(db.settings().get(Settings.GOAL_REMINDED)).toMutableMap()
    val out = ArrayList<GoalView>()
    for (v in goalsNow()) {
        if (!v.goal.remind || v.line.reached) continue
        if (sent[v.id] == ym) continue
        val day = app.trackit.core.recurring.DayRule.dateIn(ym, remindDayOf(v.goal))
        if (today.isBefore(day)) continue
        out += v; sent[v.id] = ym
    }
    if (out.isNotEmpty()) db.settings().put(SettingEntity(Settings.GOAL_REMINDED, sent.entries.joinToString(",") { "${it.key}=${it.value}" }))
    out
}

private fun parseReminded(s: String?): Map<Long, YearMonth> =
    s.orEmpty().split(',').mapNotNull { p ->
        val (a, b) = p.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
        val id = a.toLongOrNull() ?: return@mapNotNull null
        runCatching { YearMonth.parse(b) }.getOrNull()?.let { id to it }
    }.toMap()

fun Repo.observeGoals() = db.goals().observeAll()
fun Repo.observeGoalSteps() = db.goals().observeSteps()
