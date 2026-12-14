package app.trackit.core.sms

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Round 8: card AutoPay and e-mandate messages (docs/round8-ids.txt). Test names start with their id.
 * The first message is the owner's HDFC Netflix AutoPay alert word for word, with sample card digits and mandate id.
 * Banks don't publish their alert texts, so the other formats are the usual shapes, written here as samples.
 */
class Round8SmsTest {
    private val day = LocalDate.parse("2026-12-15")
    private val hdfc = "AutoPay (E-mandate) Success! For NETFLIX Txn Amt:INR649.00 Dt:15/12/2026 Via:HDFC Bank CC 4417 " +
        "Mandate ID: SAMPLE01 For queries/block+reissue, Call 18002586161/SMS BLOCK CC 4417 to 7308080808"

    private fun parsed(sender: String, body: String, received: LocalDate = day): ParsedSms {
        val r = SmsReader.read(sender, body, received)
        assertTrue(r is SmsResult.Parsed, "want a transaction, got $r for: $body")
        return (r as SmsResult.Parsed).sms
    }

    private fun ignored(sender: String, body: String, want: IgnoreReason) =
        assertEquals(SmsResult.Ignored(want), SmsReader.read(sender, body, day), body)

    @Test fun `R8-1 the HDFC AutoPay success alert is a spend of 649 at Netflix on 15 Dec`() {
        val p = parsed("JM-HDFCBK-S", hdfc)
        assertEquals(Direction.DEBIT, p.direction)
        assertEquals("649.00", p.amount.toBigDecimal().setScale(2).toPlainString())
        assertEquals("NETFLIX", p.payee)
        assertEquals(LocalDate.parse("2026-12-15"), p.date)
        assertEquals(false, p.refund)
        assertEquals(false, p.cardBill)
    }

    @Test fun `R8-1 other AutoPay, e-mandate and standing instruction successes are spends`() {
        val cases = listOf(
            Triple("VM-ICICIT", "Standing Instruction executed successfully. Amt Rs 299.00 towards YOUTUBE PREMIUM on Card ending 1234 on 15-12-26.", "YOUTUBE PREMIUM" to "299.00"),
            Triple("AD-SBIINB", "Your SI for Rs 1,500.00 towards SAMPLE INSURANCE has been processed successfully from A/c XX6630 on 15-12-26.", "SAMPLE INSURANCE" to "1500.00"),
            Triple("VK-AXISBK", "E-mandate payment successful. INR 199.00 for SAMPLE MUSIC via Axis Bank Card XX5521 on 15-12-2026.", "SAMPLE MUSIC" to "199.00"),
            Triple("JM-HDFCBK", "Rs.499.00 debited via e-mandate on HDFC Bank CC XX4417 for SAMPLE CLOUD on 15-12-26.", "SAMPLE CLOUD" to "499.00"),
        )
        for ((sender, body, want) in cases) {
            val p = parsed(sender, body)
            assertEquals(Direction.DEBIT, p.direction, body)
            assertEquals(want.first, p.payee, body)
            assertEquals(want.second, p.amount.toBigDecimal().setScale(2).toPlainString(), body)
        }
    }

    @Test fun `R8-1 failed, upcoming and set-up mandate messages move no money`() {
        ignored("JM-HDFCBK-S", hdfc.replace("Success!", "Failed!"), IgnoreReason.FAILED)
        ignored("JM-HDFCBK-S", "AutoPay (E-mandate) Alert! INR649.00 will be debited on 15/12/2026 for NETFLIX via HDFC Bank CC 4417.", IgnoreReason.DUE)
        ignored("VM-ICICIT", "Upcoming AutoPay of INR 649.00 for NETFLIX on your Card XX1234 on 15-12-26. To opt out visit the link.", IgnoreReason.DUE)
        ignored("JM-HDFCBK-S", "E-mandate for NETFLIX successfully registered on HDFC Bank CC 4417. Max Amt Rs 15000.", IgnoreReason.NO_TXN)
        ignored("JM-HDFCBK-S", "Your AutoPay for NETFLIX on HDFC Bank CC 4417 has been cancelled successfully.", IgnoreReason.NO_TXN)
        ignored("VM-ICICIT", "AutoPay of Rs 649.00 for NETFLIX on Card XX1234 was declined.", IgnoreReason.FAILED)
    }

    @Test fun `R8-2 CC and a card ending are read as a credit card`() {
        val p = parsed("JM-HDFCBK-S", hdfc)
        assertEquals("4417", p.last4)
        assertEquals(Instrument.CREDIT_CARD, p.instrument)
        val x = parsed("JM-HDFCBK", "Rs.499.00 debited via e-mandate on HDFC Bank CC XX4417 for SAMPLE CLOUD on 15-12-26.")
        assertEquals("4417", x.last4)
        assertEquals(Instrument.CREDIT_CARD, x.instrument)
        val card = parsed("VM-ICICIT", "Standing Instruction executed successfully. Amt Rs 299.00 towards YOUTUBE PREMIUM on Card ending 1234 on 15-12-26.")
        assertEquals("1234", card.last4)
        assertEquals(Instrument.CREDIT_CARD, card.instrument)
    }

    @Test fun `R8-2 a bank payment towards CC 4417 is still a card bill from the bank`() {
        val p = parsed("JM-HDFCBK", "Rs 5,000.00 debited from A/c XX6630 on 15-12-26 towards HDFC Bank CC XX4417. Avl Bal Rs 20,000.00")
        assertEquals(true, p.cardBill)
        assertEquals("6630", p.last4)
        assertEquals("4417", p.otherLast4)
        assertEquals(Instrument.BANK, p.instrument)
    }

    @Test fun `R8-4 an old alert sent again keeps the date it states`() {
        val later = LocalDate.parse("2026-12-14")
        val p = parsed("JM-HDFCBK-S", hdfc.replace("Dt:15/12/2026", "Dt:20/10/2026"), later)
        assertEquals(LocalDate.parse("2026-10-20"), p.date)
        // An unlabelled date far back is still not trusted, as before.
        val q = parsed("JM-HDFCBK", "Rs 250.00 debited from A/c XX6630 on 20-10-26 to SAMPLE SHOP.", later)
        assertEquals(null, q.date)
    }
}
