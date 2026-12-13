package app.trackit.core.balance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** R6-4, sample accounts and amounts only. */
class BalanceCheckTest {
    @Test fun `the three banks he named and the other big ones have a way to ask`() {
        assertEquals(BalanceCheck(BalanceCheck.Way.SMS, "7308080808", "I want to know my Balance").copy(note = BalanceChecks.forBank("HDFC")!!.note, source = BalanceChecks.forBank("HDFC")!!.source), BalanceChecks.forBank("HDFC"))
        assertEquals("BAL", BalanceChecks.forBank("sbi")!!.text)
        assertEquals("+919223766666", BalanceChecks.forBank("SBI")!!.number)
        assertEquals("IBAL", BalanceChecks.forBank("ICICI")!!.text)
        for (b in listOf("Kotak", "PNB", "BoB", "Canara")) assertEquals(BalanceCheck.Way.CALL, BalanceChecks.forBank(b)!!.way, b)
        // Not on the bank's own site when checked: set by the person, never guessed.
        assertNull(BalanceChecks.forBank("Union Bank"))
        assertNull(BalanceChecks.forBank("Axis"))
    }

    @Test fun `a person's own setting round-trips and keeps only digits`() {
        val c = BalanceCheck.decode("SMS|+91 90000-12345 ;x|BAL 6630")!!
        assertEquals("+919000012345", c.number)
        assertEquals("BAL 6630", c.text)
        assertEquals(c, BalanceCheck.decode(c.encode()))
        assertEquals(BalanceCheck(BalanceCheck.Way.CALL, "18001234567"), BalanceCheck.decode("CALL|1800 123 4567"))
        assertNull(BalanceCheck.decode("SMS|12345|"))
        assertNull(BalanceCheck.decode("MAIL|x"))
    }

    @Test fun `balance-only replies are read`() {
        val a = BalanceReplies.read("VM-HDFCBK", "Avl Bal for A/c XX2207 is INR 12,345.00 as on 13-12-26. -HDFC Bank")
        assertNotNull(a); assertEquals("HDFC", a.bank); assertEquals("2207", a.last4); assertEquals(1_234_500, a.balance.paise)
        val b = BalanceReplies.read("AD-SBIINB", "Dear Customer, Available balance in A/c XX6630 as on 13-12-2026 is Rs 8,500.25. SBI")
        assertNotNull(b); assertEquals("SBI", b.bank); assertEquals("6630", b.last4); assertEquals(850_025, b.balance.paise)
        val c = BalanceReplies.read("JD-ICICIB", "Your A/c XX1188 has a balance of Rs. 5,000.00 on 13-Dec-26.")
        assertNotNull(c); assertEquals(500_000, c.balance.paise)
    }

    @Test fun `a transaction or a card limit is not a balance reply`() {
        assertNull(BalanceReplies.read("VM-HDFCBK", "Rs.500 debited from A/c XX2207 to Sample Shop. Avl Bal Rs 9,000.00"))
        assertNull(BalanceReplies.read("VM-HDFCBK", "Avl Limit on HDFC Bank Card XX4417 is Rs 50,000"))
        assertNull(BalanceReplies.read("VM-HDFCBK", "Your OTP is 123456"))
    }
}
