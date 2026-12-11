package app.trackit.core.sms

import app.trackit.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.random.Random

class SmsReaderTest {
    private val received = LocalDate.parse("2026-12-06")

    private fun fixtures(): List<Triple<String, String, String>> =
        javaClass.getResource("/sms/messages.tsv")!!.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { val p = it.split('\t'); Triple(p[0], p[1].replace("\\n", "\n"), p[2]) }

    @Test
    fun everyFixtureParsesAsExpected() {
        val failures = mutableListOf<String>()
        val rows = fixtures()
        for ((sender, body, expected) in rows) {
            val r = SmsReader.read(sender, body, received)
            if (expected.startsWith("IGNORE:")) {
                val want = IgnoreReason.valueOf(expected.removePrefix("IGNORE:"))
                if (r != SmsResult.Ignored(want)) failures += "$sender | $body\n   want $want, got $r"
                continue
            }
            if (r !is SmsResult.Parsed) { failures += "$sender | $body\n   want parsed, got $r"; continue }
            val p = r.sms
            for (kv in expected.split(';')) {
                val (k, v) = kv.split('=', limit = 2)
                val got: String? = when (k) {
                    "dir" -> p.direction.name
                    "amt" -> p.amount.toBigDecimal().setScale(2).toPlainString()
                    "last4" -> p.last4
                    "payee" -> p.payee
                    "inst" -> p.instrument.name
                    "bal" -> p.balance?.toBigDecimal()?.setScale(2)?.toPlainString()
                    "ref" -> p.ref
                    "date" -> p.date?.toString()
                    "refund" -> p.refund.toString()
                    "card" -> p.cardPayment.toString()
                    "bank" -> p.bank?.short ?: "none"
                    "cardbill" -> p.cardBill.toString()
                    "own" -> p.ownTransfer.toString()
                    "other" -> p.otherLast4 ?: "none"
                    else -> error("unknown key $k")
                }
                if (got != v) failures += "$sender | $body\n   $k: want '$v', got '$got'"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size} of ${rows.size} fixture checks failed:\n" + failures.joinToString("\n"))
    }

    @Test
    fun fixturesCoverEveryListedBank() {
        val banks = fixtures().mapNotNull { BankDirectory.bankFor(it.first)?.short }.groupingBy { it }.eachCount()
        for (b in listOf("HDFC", "SBI", "ICICI", "Axis", "Kotak", "Union Bank", "BoB", "PNB", "Canara", "IndusInd", "Yes Bank", "IDFC First", "AU", "Federal", "Paytm", "Amazon Pay", "PhonePe")) {
            val n = (banks[b] ?: 0) + if (b == "SBI") banks["SBI Card"] ?: 0 else 0
            assertTrue(n >= 3, "$b has $n fixtures")
        }
    }

    @Test
    fun senderHeaders() {
        assertEquals("HDFCBK", BankDirectory.header("AX-HDFCBK-S"))
        assertEquals("HDFCBK", BankDirectory.header("vm-hdfcbk"))
        assertEquals("SBIUPI", BankDirectory.header("JD-SBIUPI-T"))
        assertEquals("HDFC", BankDirectory.bankFor("AD-HDFCBK")?.short)
        assertEquals(null, BankDirectory.bankFor("+919812345678"))
    }

    @Test
    fun hashIsStableWithinAMinuteAndDiffersByBody() {
        val a = SmsReader.hash("AX-HDFCBK", "Sent Rs.1", 1_700_000_000_000)
        assertEquals(a, SmsReader.hash("VM-HDFCBK-S", "Sent Rs.1", 1_700_000_010_000))
        assertNotEquals(a, SmsReader.hash("AX-HDFCBK", "Sent Rs.2", 1_700_000_000_000))
    }

    @Test
    fun transferPairingWithinOneDayOnly() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(TransferPairing.isPair(Money(5000_00), 0, Money(5000_00), day - 1, true))
        assertFalse(TransferPairing.isPair(Money(5000_00), 0, Money(5000_00), day + 1, true))
        assertFalse(TransferPairing.isPair(Money(5000_00), 0, Money(5000_01), 10, true))
        assertFalse(TransferPairing.isPair(Money(5000_00), 0, Money(5000_00), 10, false))
    }

    @Test
    fun randomInputNeverThrows() {
        val rnd = Random(7)
        val words = listOf("Rs", "INR", "₹", "debited", "credited", "A/c", "XX", "card", "to", "from", "UPI/", "@", "Avl", "Bal", ".", ",", "on", "12-12-26", "1,23,456.78", "NACH-DR-", "-")
        repeat(3000) {
            val body = if (it % 2 == 0) String(CharArray(rnd.nextInt(0, 200)) { rnd.nextInt(0, 0x3000).toChar() })
            else List(rnd.nextInt(0, 40)) { words[rnd.nextInt(words.size)] }.joinToString(" ")
            SmsReader.read(if (it % 3 == 0) "AX-HDFCBK" else "XY-ABCDEF", body, received)
        }
    }
}
