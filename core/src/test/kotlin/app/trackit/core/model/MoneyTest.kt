package app.trackit.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoneyTest {
    @Test fun parsesCommonForms() {
        assertEquals(64_000L, Money.parse("640")!!.paise)
        assertEquals(64_050L, Money.parse("640.5")!!.paise)
        assertEquals(12_000_000L, Money.parse("1,20,000")!!.paise)
        assertEquals(123_456_789L, Money.parse("₹ 12,34,567.89")!!.paise)
        assertEquals(48_600L, Money.parse("Rs.486")!!.paise)
        assertEquals(200_000L, Money.parse("INR 2,000.00")!!.paise)
        assertEquals(10_000L, Money.parse("rs 100")!!.paise)
    }

    @Test fun rejectsBadInput() {
        listOf("", " ", "-5", "1.234", "abc", "12a", ".5", "₹").forEach { assertNull(Money.parse(it), it) }
        assertNull(Money.parsePositive("0"))
        assertNull(Money.parsePositive("0.00"))
    }

    @Test fun arithmetic() {
        assertEquals(Money(150), Money(100) + Money(50))
        assertEquals(Money(33), Money(100).div(3))
        assertEquals(Money(110_000), Money(100_000).percentBp(11_000))
        assertEquals(Money(300), listOf(Money(100), Money(200)).sum())
    }
}
