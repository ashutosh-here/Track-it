package app.trackit.core.recurring

import app.trackit.core.model.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

/** The schedule part of a repeating item (RC-1). */
data class Schedule(
    val start: LocalDate,
    val dayOfMonth: Int,
    val everyMonths: Int = 1,
    val end: LocalDate? = null,
    val maxCount: Int? = null,
) {
    init {
        require(dayOfMonth in 1..31) { "day of month must be 1 to 31" }
        require(everyMonths >= 1) { "must repeat at least every month" }
    }
}

/** A yearly rise: [percentBp] basis points (10% = 1000) applied every year in [month]. */
data class Rise(val percentBp: Int, val month: Month)

object Recurrence {
    private fun dateIn(ym: YearMonth, day: Int): LocalDate = ym.atDay(minOf(day, ym.lengthOfMonth()))

    /** Every due date in [from]..[to], inclusive, in order. Day 31 falls on the last day of shorter months. */
    fun dueDates(s: Schedule, from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var ym = YearMonth.from(s.start)
        var n = 0
        // First occurrence is in the start month if the day has not passed, else the next step.
        if (dateIn(ym, s.dayOfMonth) < s.start) ym = ym.plusMonths(s.everyMonths.toLong())
        while (true) {
            val d = dateIn(ym, s.dayOfMonth)
            if (d > to) break
            if (s.end != null && d > s.end) break
            n++
            if (s.maxCount != null && n > s.maxCount) break
            if (d >= from) out += d
            ym = ym.plusMonths(s.everyMonths.toLong())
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
