package app.trackit.core.format

import app.trackit.core.model.Money
import kotlin.test.Test
import kotlin.test.assertEquals

class RupeesTest {
    @Test fun indianGrouping() {
        val cases = mapOf(0L to "0", 999L to "999", 1_000L to "1,000", 99_999L to "99,999", 100_000L to "1,00,000",
            1_234_567L to "12,34,567", 1_234_567_890L to "1,23,45,67,890")
        cases.forEach { (n, s) -> assertEquals(s, Rupees.group(n)) }
    }

    @Test fun formatShowsPaiseOnlyWhenNeeded() {
        assertEquals("₹1,20,000", Rupees.format(Money.ofRupees(120_000)))
        assertEquals("₹640.50", Rupees.format(Money(64_050)))
        assertEquals("₹640.00", Rupees.format(Money(64_000), alwaysPaise = true))
        assertEquals("−₹1,000", Rupees.format(Money(-100_000)))
        assertEquals("1,000", Rupees.format(Money(100_000), symbol = false))
    }

    @Test fun compact() {
        assertEquals("₹950", Rupees.compact(Money.ofRupees(950)))
        assertEquals("₹14.2k", Rupees.compact(Money.ofRupees(14_200)))
        assertEquals("₹1.2L", Rupees.compact(Money.ofRupees(120_000)))
        assertEquals("₹3.4Cr", Rupees.compact(Money.ofRupees(34_000_000)))
        assertEquals("₹5k", Rupees.compact(Money.ofRupees(5_000)))
    }
}
