package app.trackit.core.recurring

import app.trackit.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

/** How often a repeating item comes round (R3-13). */
enum class Every { DAY, WEEK, MONTH, YEAR }

/**
 * The schedule part of a repeating item (RC-1, R3-13). Monthly and yearly items fall on [dayOfMonth];
 * daily and weekly ones count from [start]. [everyMonths] is the step for monthly items, [step] for the others.
 */
data class Schedule(
    val start: LocalDate,
    val dayOfMonth: Int,
    val everyMonths: Int = 1,
    val end: LocalDate? = null,
    val maxCount: Int? = null,
    val unit: Every = Every.MONTH,
    val step: Int = 1,
) {
    init {
        require(dayOfMonth in 1..31) { "day of month must be 1 to 31" }
        require(everyMonths >= 1) { "must repeat at least every month" }
        require(step >= 1) { "must repeat at least every 1" }
    }

    /** Months between dates for monthly and yearly items. */
    val monthStep: Int get() = when (unit) { Every.YEAR -> 12 * step; else -> everyMonths }

    /** About how many times a month it comes round, for monthly totals. */
    fun perMonth(): Double = when (unit) {
        Every.DAY -> 30.4375 / step
        Every.WEEK -> 30.4375 / (7.0 * step)
        Every.MONTH -> 1.0 / everyMonths
        Every.YEAR -> 1.0 / (12.0 * step)
    }
}

/** A yearly rise: [percentBp] basis points (10% = 1000) applied every year in [month]. */
data class Rise(val percentBp: Int, val month: Month)

object Recurrence {
    private fun dateIn(ym: YearMonth, day: Int): LocalDate = ym.atDay(minOf(day, ym.lengthOfMonth()))

    /** Every due date in [from]..[to], inclusive, in order. Day 31 falls on the last day of shorter months. */
    fun dueDates(s: Schedule, from: LocalDate, to: LocalDate): List<LocalDate> {
        if (s.unit == Every.DAY || s.unit == Every.WEEK) {
            val days = if (s.unit == Every.DAY) s.step.toLong() else 7L * s.step
            val out = mutableListOf<LocalDate>()
            var d = s.start
            var n = 0
            // Skip ahead to near [from] without walking every day of a long history.
            if (from > d) {
                val k = java.time.temporal.ChronoUnit.DAYS.between(d, from) / days
                if (s.maxCount == null || k < s.maxCount) { d = d.plusDays(k * days); n = k.toInt() }
            }
            while (d <= to) {
                if (s.end != null && d > s.end) break
                n++
                if (s.maxCount != null && n > s.maxCount) break
                if (d >= from) out += d
                d = d.plusDays(days)
            }
            return out
        }
        val out = mutableListOf<LocalDate>()
        var ym = YearMonth.from(s.start)
        var n = 0
        // First occurrence is in the start month if the day has not passed, else the next step.
        if (dateIn(ym, s.dayOfMonth) < s.start) ym = ym.plusMonths(s.monthStep.toLong())
        while (true) {
            val d = dateIn(ym, s.dayOfMonth)
            if (d > to) break
            if (s.end != null && d > s.end) break
            n++
            if (s.maxCount != null && n > s.maxCount) break
            if (d >= from) out += d
            ym = ym.plusMonths(s.monthStep.toLong())
        }
        return out
    }

    fun nextDue(s: Schedule, after: LocalDate): LocalDate? = dueDates(s, after, after.plusYears(5)).firstOrNull()

    /** Number of rise months (1st of [Rise.month]) after the start month and on or before [date]. */
    fun risesBy(start: LocalDate, rise: Rise, date: LocalDate): Int {
        var count = 0
        var y = start.year
        while (true) {
            val riseDay = LocalDate.of(y, rise.month, 1)
            if (riseDay > date) break
            if (YearMonth.from(riseDay) > YearMonth.from(start)) count++
            y++
        }
        return count
    }

    /** The amount due on [date], with the yearly rise compounded and rounded to the rupee each year. */
    fun amountOn(base: Money, start: LocalDate, rise: Rise?, date: LocalDate): Money {
        if (rise == null) return base
        var v = base.toBigDecimal()
        repeat(risesBy(start, rise, date)) {
            v = v.multiply(BigDecimal.ONE + BigDecimal(rise.percentBp).movePointLeft(4)).setScale(0, RoundingMode.HALF_UP)
        }
        return Money(v.movePointRight(2).toLong())
    }

    /** Total of the given rules' amounts due in [month] (used for fixed bills, PL-2). */
    fun dueInMonth(s: Schedule, month: YearMonth): List<LocalDate> = dueDates(s, month.atDay(1), month.atEndOfMonth())
}

/** Links an SMS to a repeating item (RC-3): amount within 2 %, date within 3 days of a due date. */
object RecurringMatch {
    /** The due date of [s] that an SMS of [amount] on [date] belongs to, or null. */
    fun dueFor(s: Schedule, base: Money, rise: Rise?, amount: Money, date: LocalDate): LocalDate? =
        Recurrence.dueDates(s, date.minusDays(3), date.plusDays(3))
            .filter { closeEnough(Recurrence.amountOn(base, s.start, rise, it), amount) }
            .minByOrNull { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(it, date)) }

    fun closeEnough(expected: Money, actual: Money): Boolean =
        kotlin.math.abs(expected.paise - actual.paise) * 100 <= expected.paise * 2
}
