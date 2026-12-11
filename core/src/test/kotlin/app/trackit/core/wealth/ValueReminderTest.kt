package app.trackit.core.wealth

import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ValueReminderTest {
    private val d = LocalDate.of(2026, 12, 1)

    @Test fun firstOfMonthWithHoldings() = assertTrue(ValueReminder.due(d, true, 3, YearMonth.of(2026, 11), LocalDate.of(2026, 11, 2)))
    @Test fun offOrNothingToUpdate() {
        assertFalse(ValueReminder.due(d, false, 3, null, null))
        assertFalse(ValueReminder.due(d, true, 0, null, null))
    }
    @Test fun onceAMonth() = assertFalse(ValueReminder.due(d.plusDays(4), true, 3, YearMonth.of(2026, 12), null))
    @Test fun skippedWhenAlreadyUpdated() = assertFalse(ValueReminder.due(d.plusDays(2), true, 3, null, LocalDate.of(2026, 12, 2)))
    @Test fun laterInMonthIfMissed() = assertTrue(ValueReminder.due(d.plusDays(9), true, 2, YearMonth.of(2026, 11), null))
}
