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
}
