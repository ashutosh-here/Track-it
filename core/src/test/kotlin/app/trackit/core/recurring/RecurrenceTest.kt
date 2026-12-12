package app.trackit.core.recurring

import app.trackit.core.model.Money
import java.time.LocalDate
import java.time.Month
import kotlin.test.Test
import kotlin.test.assertEquals

class RecurrenceTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun day31ClampsToMonthEnd() {
        val s = Schedule(d(2027, 1, 1), 31)
        assertEquals(listOf(d(2027, 1, 31), d(2027, 2, 28), d(2027, 3, 31), d(2027, 4, 30)), Recurrence.dueDates(s, d(2027, 1, 1), d(2027, 4, 30)))
        assertEquals(d(2028, 2, 29), Recurrence.dueDates(Schedule(d(2028, 2, 1), 31), d(2028, 2, 1), d(2028, 2, 29)).single())
    }

    @Test fun everyThreeMonthsAndYearly() {
        assertEquals(listOf(d(2027, 1, 5), d(2027, 4, 5), d(2027, 7, 5)), Recurrence.dueDates(Schedule(d(2027, 1, 1), 5, 3), d(2027, 1, 1), d(2027, 9, 1)))
        assertEquals(listOf(d(2027, 3, 10), d(2028, 3, 10)), Recurrence.dueDates(Schedule(d(2027, 3, 1), 10, 12), d(2027, 1, 1), d(2028, 12, 31)))
    }

    @Test fun startAfterDayMovesToNextMonth() {
        assertEquals(d(2027, 2, 5), Recurrence.dueDates(Schedule(d(2027, 1, 20), 5), d(2027, 1, 1), d(2027, 2, 28)).first())
    }

    @Test fun endDateAndMaxCount() {
        assertEquals(3, Recurrence.dueDates(Schedule(d(2027, 1, 1), 1, maxCount = 3), d(2027, 1, 1), d(2028, 1, 1)).size)
        assertEquals(2, Recurrence.dueDates(Schedule(d(2027, 1, 1), 1, end = d(2027, 2, 15)), d(2027, 1, 1), d(2028, 1, 1)).size)
    }

    @Test fun missedDatesAfterGapListedOnce() {
        val s = Schedule(d(2026, 1, 1), 1)
        assertEquals(listOf(d(2026, 11, 1), d(2026, 12, 1)), Recurrence.dueDates(s, d(2026, 10, 25), d(2026, 12, 5)))
    }

    @Test fun rentRisesEveryJanuary() {
        val start = d(2026, 12, 1)
        val rise = Rise(1000, Month.JANUARY)
        val base = Money.ofRupees(11_000)
        assertEquals(Money.ofRupees(11_000), Recurrence.amountOn(base, start, rise, d(2026, 12, 1)))
        assertEquals(Money.ofRupees(12_100), Recurrence.amountOn(base, start, rise, d(2027, 1, 1)))
        assertEquals(Money.ofRupees(12_100), Recurrence.amountOn(base, start, rise, d(2027, 12, 1)))
        assertEquals(Money.ofRupees(13_310), Recurrence.amountOn(base, start, rise, d(2028, 1, 1)))
    }

    @Test fun noRiseInStartMonth() {
        assertEquals(0, Recurrence.risesBy(d(2027, 1, 1), Rise(1000, Month.JANUARY), d(2027, 1, 31)))
    }

    // R3-13: daily, weekly, yearly and custom steps.
    @Test fun dailyWeeklyYearlyAndCustom() {
        assertEquals(listOf(d(2027, 1, 30), d(2027, 1, 31), d(2027, 2, 1)), Recurrence.dueDates(Schedule(d(2027, 1, 1), 1, unit = Every.DAY), d(2027, 1, 30), d(2027, 2, 1)))
        assertEquals(listOf(d(2027, 1, 4), d(2027, 1, 11), d(2027, 1, 18)), Recurrence.dueDates(Schedule(d(2027, 1, 4), 4, unit = Every.WEEK), d(2027, 1, 1), d(2027, 1, 20)))
        assertEquals(listOf(d(2027, 1, 4), d(2027, 1, 18)), Recurrence.dueDates(Schedule(d(2027, 1, 4), 4, unit = Every.WEEK, step = 2), d(2027, 1, 1), d(2027, 1, 31)))
        assertEquals(listOf(d(2027, 3, 10), d(2028, 3, 10)), Recurrence.dueDates(Schedule(d(2027, 3, 1), 10, unit = Every.YEAR), d(2027, 1, 1), d(2028, 12, 31)))
        // Every 3 days, five times, read from the middle.
        assertEquals(listOf(d(2027, 1, 7), d(2027, 1, 10), d(2027, 1, 13)), Recurrence.dueDates(Schedule(d(2027, 1, 1), 1, unit = Every.DAY, step = 3, maxCount = 5), d(2027, 1, 6), d(2027, 2, 1)))
        assertEquals(4.348, Schedule(d(2027, 1, 1), 1, unit = Every.WEEK).perMonth(), 0.01)
    }
}
