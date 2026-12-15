package app.trackit.core.goals

import app.trackit.core.model.Money
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import java.time.LocalDate

/**
 * R10-6..R10-10: a goal sets aside part of money the owner already holds (a bank account, cash or a holding). It is an
 * earmark, never a new pot: net worth is the same with or without goals, and the money stays where it is.
 */
data class GoalInfo(
    val id: Long,
    val name: String,
    val target: Money,
    val saved: Money,
    val targetDate: LocalDate? = null,
    val repeat: Money? = null,
    val schedule: Schedule? = null,
)

/** One goal on screen: progress, what is left, when it should be reached, and its share of all set-aside money. */
data class GoalLine(
    val info: GoalInfo,
    val left: Money,
    /** Saved minus target: positive is more than needed, negative is still to go. */
    val gap: Money,
    val percent: Int,
    val reached: Boolean,
    val finish: LocalDate?,
    /** On course for the target date, when both a date and a finish date are known. */
    val onTime: Boolean?,
    val share: Int,
)

object GoalMath {
    fun left(target: Money, saved: Money): Money = if (saved >= target) Money.ZERO else target - saved

    fun percent(saved: Money, target: Money): Int =
        if (target.paise <= 0) 0 else Math.round(saved.paise.coerceAtLeast(0) * 100.0 / target.paise).toInt()

    /**
     * R10-8b: the first due date of the repeating amount by which the saved money reaches the target, counting from
     * the day after [today]. Null when there is no repeating amount, or it would take more than 50 years.
     */
    fun finish(saved: Money, target: Money, repeat: Money?, schedule: Schedule?, today: LocalDate): LocalDate? {
        if (saved >= target) return today
        if (repeat == null || repeat.paise <= 0 || schedule == null) return null
        var have = saved
        for (d in Recurrence.dueDates(schedule, today.plusDays(1), today.plusYears(50))) {
            have += repeat
            if (have >= target) return d
        }
        return null
    }

    /**
     * R10-6b: the most that can be set aside in a holding or account that has [value], when other goals already set
     * aside [others] there. Never below zero.
     */
    fun room(value: Money, others: Money): Money = if (value > others) value - others else Money.ZERO

    /** How much of [want] fits, given the room left. */
    fun fit(want: Money, room: Money): Money = if (want > room) room else want

    /** R10-9a: a goal tells the owner once when it is reached; dropping below the target arms it again. */
    fun shouldTell(saved: Money, target: Money, alreadyTold: Boolean): Boolean = target.paise > 0 && saved >= target && !alreadyTold

    fun lines(goals: List<GoalInfo>, today: LocalDate): List<GoalLine> {
        val total = goals.fold(0L) { a, g -> a + g.saved.paise.coerceAtLeast(0) }
        return goals.map { g ->
            val finish = finish(g.saved, g.target, g.repeat, g.schedule, today)
            GoalLine(
                g, left(g.target, g.saved), g.saved - g.target, percent(g.saved, g.target), g.target.paise > 0 && g.saved >= g.target,
                finish, if (g.targetDate != null && finish != null) !finish.isAfter(g.targetDate) else null,
                if (total > 0) Math.round(g.saved.paise.coerceAtLeast(0) * 100.0 / total).toInt() else 0,
            )
        }
    }

    /** Saved money after each step, oldest first, for the progress chart (R10-8b). */
    fun progress(steps: List<Pair<LocalDate, Money>>): List<Pair<LocalDate, Money>> {
        var run = Money.ZERO
        return steps.sortedBy { it.first }.groupBy { it.first }.map { (d, l) -> run += l.fold(Money.ZERO) { a, x -> a + x.second }; d to run }
    }
}
