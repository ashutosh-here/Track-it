package app.trackit.core.sms

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Round 12 (docs/round12-ids.txt): the owner's HDFC card UPI alert as his phone shows it, one line per part.
 * Word for word except the card digits (sample 4417), the UPI handle (sample) and the reference (sample).
 */
class Round12SmsTest {
    private val day = LocalDate.parse("2026-12-16")
    private val lines = listOf(
        "Txn Rs.80.00", "On HDFC Bank Card 4417", "At *5150@ptybl", "by UPI 790542180001", "On 16-12",
        "Not You?", "Call 18002586161/SMS BLOCK", "CC 4417 to 7308080808",
    )

    private fun spend(body: String, received: LocalDate = day): ParsedSms {
        val r = SmsReader.read("VM-HDFCBK-S", body, received)
        assertTrue(r is SmsResult.Parsed, "want a transaction, got $r for: $body")
        return (r as SmsResult.Parsed).sms
    }

    private fun check(p: ParsedSms, rupees: String, handle: String, date: LocalDate) {
        assertEquals(Direction.DEBIT, p.direction)
        assertEquals(rupees, p.amount.toBigDecimal().setScale(2).toPlainString())
        assertEquals(Instrument.CREDIT_CARD, p.instrument)
        assertEquals("4417", p.last4)
        assertTrue(p.payee?.contains(handle) == true, "payee ${p.payee}")
        assertEquals(date, p.date)
        assertEquals(false, p.guessed)
    }

    @Test fun `R12-1a his card UPI alert with its line breaks is an 80 rupee spend on the HDFC card`() {
        check(spend(lines.joinToString("\n")), "80.00", "5150@ptybl", day)
    }

    @Test fun `R12-1b the same alert with Windows line breaks, on one line, and the 45 rupee one read the same`() {
        check(spend(lines.joinToString("\r\n")), "80.00", "5150@ptybl", day)
        check(spend(lines.joinToString(" ")), "80.00", "5150@ptybl", day)
        val earlier = lines.joinToString("\n").replace("80.00", "45.00").replace("5150@ptybl", "1289@ybl").replace("16-12", "15-12")
        check(spend(earlier, day.minusDays(1)), "45.00", "1289@ybl", day.minusDays(1))
    }

    @Test fun `R12-1b the phone numbers and the reference are never read as the amount`() {
        val p = spend(lines.joinToString("\n"))
        assertTrue(p.amount.toBigDecimal().toDouble() == 80.0)
        assertTrue(p.payee?.contains("BLOCK", ignoreCase = true) != true, "payee ${p.payee}")
    }
}
