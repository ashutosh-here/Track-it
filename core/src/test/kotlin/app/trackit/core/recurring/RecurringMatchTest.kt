package app.trackit.core.recurring

import app.trackit.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate

class RecurringMatchTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val netflix = Schedule(start = d("2026-01-03"), dayOfMonth = 3)

    @Test
    fun matchesWithinTwoPercentAndThreeDays() {
        assertEquals(d("2026-12-03"), RecurringMatch.dueFor(netflix, Money(519_00), null, Money(519_00), d("2026-12-03")))
        assertEquals(d("2026-12-03"), RecurringMatch.dueFor(netflix, Money(519_00), null, Money(529_00), d("2026-12-05")))
        assertEquals(d("2026-12-03"), RecurringMatch.dueFor(netflix, Money(519_00), null, Money(510_00), d("2026-11-30")))
    }

    @Test
    fun rejectsFarAmountsAndDates() {
        assertNull(RecurringMatch.dueFor(netflix, Money(519_00), null, Money(549_00), d("2026-12-03")))
        assertNull(RecurringMatch.dueFor(netflix, Money(519_00), null, Money(519_00), d("2026-12-07")))
    }

    @Test
    fun usesTheRisenAmount() {
        val rent = Schedule(start = d("2026-06-01"), dayOfMonth = 1)
        val rise = Rise(1000, java.time.Month.JANUARY)
        assertEquals(d("2027-01-01"), RecurringMatch.dueFor(rent, Money(8_800_00), rise, Money(9_680_00), d("2027-01-01")))
        assertNull(RecurringMatch.dueFor(rent, Money(8_800_00), rise, Money(8_800_00), d("2027-01-01")))
    }
}
