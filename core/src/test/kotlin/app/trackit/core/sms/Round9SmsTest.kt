package app.trackit.core.sms

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Round 9: card spends with no debit word, and a Review fallback for new wordings (docs/round9-ids.txt).
 * Test names start with their id. The first message is the owner's HDFC UPI-on-card alert word for word,
 * with sample card digits. Banks don't publish their alert texts, so the sibling formats are the usual
 * shapes, written here as samples, not the owner's messages.
 */
class Round9SmsTest {
    private val day = LocalDate.parse("2026-12-15")
    private val his = "Txn Rs.45.00 On HDFC Bank Card 4417 At *1289@ybl by UPI 671546339355 On 15-12 Not You? " +
        "Call 18002586161/ SMS BLOCK CC 4417 to 7308080808"

    private fun parsed(sender: String, body: String, received: LocalDate = day): ParsedSms {
        val r = SmsReader.read(sender, body, received)
        assertTrue(r is SmsResult.Parsed, "want a transaction, got $r for: $body")
        return (r as SmsResult.Parsed).sms
    }

    private fun out(sender: String, body: String) {
        val r = SmsReader.read(sender, body, day)
        assertTrue(r is SmsResult.Ignored, "want no transaction, got $r for: $body")
    }

    private fun amt(p: ParsedSms) = p.amount.toBigDecimal().setScale(2).toPlainString()

    @Test fun `R9-1 the HDFC Txn Rs UPI-on-card alert is a 45 rupee spend on credit card 4417`() {
        val p = parsed("VM-HDFCBK-S", his)
        assertEquals(Direction.DEBIT, p.direction)
        assertEquals("45.00", amt(p))
        assertEquals(Instrument.CREDIT_CARD, p.instrument)
        assertEquals("4417", p.last4)
        assertTrue(p.payee?.contains("1289@ybl") == true, "payee ${p.payee}")
        assertEquals(LocalDate.parse("2026-12-15"), p.date)
        assertEquals("671546339355", p.ref)
        assertFalse(p.guessed, "a known wording is read for sure, not guessed")
        assertFalse(p.cardBill); assertFalse(p.cardPayment); assertFalse(p.refund)
    }

    @Test fun `R9-1 BLOCK CC, phone numbers and the UPI ref are never the payee or the amount`() {
        val p = parsed("VM-HDFCBK-S", his)
        assertFalse(p.payee.orEmpty().contains("BLOCK", ignoreCase = true))
        assertFalse(p.payee.orEmpty().contains("7308080808") || p.payee.orEmpty().contains("18002586161"))
        assertEquals("45.00", amt(p))
        assertEquals(null, p.otherLast4)
    }

    @Test fun `R9-1 a day-month date without a year takes the year that puts it just before the message`() {
        val jan = parsed("VM-HDFCBK-S", his.replace("On 15-12", "On 31-12"), LocalDate.parse("2027-01-02"))
        assertEquals(LocalDate.parse("2026-12-31"), jan.date)
    }

    @Test fun `R9-4 sibling HDFC, SBI, Axis and ICICI formats are spends (samples)`() {
        data class C(val sender: String, val body: String, val amount: String, val last4: String, val instrument: Instrument)
        val cases = listOf(
            C("VM-HDFCBK", "Sent Rs.250.00 From HDFC Bank A/C *6630 To SAMPLE SHOP On 15/12/26 Ref 634512345678 Not You? Call 18002586161", "250.00", "6630", Instrument.BANK),
            C("VM-HDFCBK", "Spent Rs.1,299.00 On HDFC Bank Card 4417 At SAMPLE STORE On 2026-12-15:18:41:00 Not You? Call 18002586161", "1299.00", "4417", Instrument.CREDIT_CARD),
            C("AD-SBICRD", "Txn of Rs.320.00 on SBI Credit Card ending 5521 at SAMPLE STORE on 15/12/26. Not you? Call 18001801290", "320.00", "5521", Instrument.CREDIT_CARD),
            C("AX-AXISBK", "INR 560.00 spent on Axis Bank Card no. XX5521 at SAMPLE CAFE on 15-12-26. Avl Lmt INR 40,000.00", "560.00", "5521", Instrument.CREDIT_CARD),
            C("VM-ICICIT", "Txn of INR 89.00 on ICICI Bank Credit Card XX5521 at SAMPLE APP on 15-Dec-26 by UPI 634512345679", "89.00", "5521", Instrument.CREDIT_CARD),
        )
        for (c in cases) {
            val p = parsed(c.sender, c.body)
            assertEquals(Direction.DEBIT, p.direction, c.body)
            assertEquals(c.amount, amt(p), c.body)
            assertEquals(c.last4, p.last4, c.body)
            assertEquals(c.instrument, p.instrument, c.body)
            assertFalse(p.guessed, c.body)
        }
    }

    @Test fun `R9-2 a new bank wording with an amount and an ending goes to Review as a likely spend`() {
        val cases = listOf(
            "Rs.75.00 on HDFC Bank Card 4417 at SAMPLE KIOSK on 15-12-26. Not you? Call 18002586161",
            "INR 120.00 via HDFC Bank A/c XX6630 at SAMPLE MART on 15/12/26",
        )
        for (b in cases) {
            val p = parsed("VM-HDFCBK", b)
            assertTrue(p.guessed, b)
            assertEquals(Direction.DEBIT, p.direction, b)
            assertTrue(p.last4 == "4417" || p.last4 == "6630", b)
        }
    }

    @Test fun `R9-3 OTPs, balances, bills, promos, declines, upcoming debits and service notes stay out`() {
        val samples = listOf(
            "OTP for txn of Rs.45.00 on HDFC Bank Card 4417 at SAMPLE SHOP is 123456. Do not share it with anyone.",
            "Available balance in HDFC Bank A/c XX6630 on 15-12-26 is Rs.12,345.00",
            "Your HDFC Bank Card 4417 statement is ready. Total Amt Due Rs.4,500.00, Min Amt Due Rs.225.00, due by 05-01-27",
            "Txn of Rs.45.00 on HDFC Bank Card 4417 at SAMPLE SHOP declined due to incorrect PIN",
            "Rs.649.00 will be debited from HDFC Bank Card 4417 on 18-12-26 towards SAMPLE SUBSCRIPTION",
            "Get cashback up to Rs.500 on your HDFC Bank Card 4417. Click here to apply now",
            "Rs.5,000 credit limit increase available on HDFC Bank Card 4417. Click here",
            "You have earned 120 reward points worth Rs.30.00 on HDFC Bank Card 4417",
            "Beneficiary SAMPLE NAME added to HDFC Bank A/c XX6630 for up to Rs.1,00,000. Not you? Call 18002586161",
            "HDFC Bank Card 4417 has been blocked as requested. Rs.0.00 outstanding. Call 18002586161",
        )
        for (b in samples) out("VM-HDFCBK", b)
    }

    @Test fun `R9-2 a guess needs a known bank sender, an amount and an ending`() {
        out("VM-SWIGGY", "Rs.75.00 on Card 4417 at SAMPLE KIOSK on 15-12-26")
        out("VM-HDFCBK", "Rs.75.00 at SAMPLE KIOSK on 15-12-26")
        out("VM-HDFCBK", "Card 4417 used at SAMPLE KIOSK on 15-12-26")
    }

    @Test fun `R9-5 earlier rounds still read the same`() {
        val net = "AutoPay (E-mandate) Success! For NETFLIX Txn Amt:INR649.00 Dt:15/12/2026 Via:HDFC Bank CC 4417 " +
            "Mandate ID: SAMPLE01 For queries/block+reissue, Call 18002586161/SMS BLOCK CC 4417 to 7308080808"
        val p = parsed("JM-HDFCBK-S", net)
        assertEquals("NETFLIX", p.payee); assertEquals("649.00", amt(p)); assertFalse(p.guessed)
        val atm = parsed("VM-HDFCBK", "Rs.2,000.00 withdrawn at ATM using Card xx4417 on 15-12-26 from A/c XX6630")
        assertEquals(Instrument.ATM, atm.instrument)
    }
}
