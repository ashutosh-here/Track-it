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
    /** R13-1: its part in each place, in the order the owner added them. */
    val parts: List<GoalPartView> = emptyList(),
    /** R13-3: its regular set-asides. */
    val lines: List<GoalLineEntity> = emptyList(),
    /** Set aside but not in one place. */
    val unplaced: Money = Money.ZERO,
    /** R13-4: the spends that paid for it. */
    val spends: List<Long> = emptyList(),
) {
    val id: Long get() = goal.id
    val used: Boolean get() = goal.usedAt != null
    /** R13-4d: marked Used, and no spend linked yet. */
    val waiting: Boolean get() = used && spends.isEmpty()
}

fun goalSchedule(g: GoalEntity, today: LocalDate): Schedule? {
    if (g.repeatPaise == null || g.repeatPaise <= 0) return null
    val start = g.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today
    val unit = runCatching { Every.valueOf(g.unit) }.getOrDefault(Every.MONTH)
    return Schedule(start = start, dayOfMonth = g.dayOfMonth, everyMonths = if (unit == Every.MONTH) maxOf(1, g.step) else 1, unit = unit, step = maxOf(1, g.step))
}

// Goals now live in RepoR13: several places, several set-aside lines, and Used.

suspend fun Repo.postDueGoals(): Int = r10io { db.withTransaction { postDueGoalsNow() } }

/**
 * R10-9a: goals that have just reached their target, each told once. A goal that drops below its target again can be
 * told again later.
 */
suspend fun Repo.takeReachedGoals(): List<GoalView> = r10io {
    db.withTransaction {
        val out = ArrayList<GoalView>()
        for (v in goalsNow()) {
            if (v.used) continue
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
        if (!v.goal.remind || v.line.reached || v.used) continue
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
