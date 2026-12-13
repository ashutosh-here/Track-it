package app.trackit.core.balance

import app.trackit.core.model.Money
import app.trackit.core.sms.BankDirectory
import app.trackit.core.sms.SmsReader

/**
 * R6-4: ask a bank for a savings account's balance. The app only opens the Messages app or the dialer with the
 * bank's number (and text) filled in; the person taps Send or Call themselves, from the SIM registered with the bank.
 * The bank's reply SMS then updates the balance through [BalanceReply].
 *
 * Every number and text here was taken from the bank's own website (see [source] and docs/DESIGN.md §16), read on
 * 13 Dec 2026. Banks whose own site did not show a number (Union Bank of India, Axis and others) are not guessed:
 * the person types the number and text once, from the bank's site or its welcome SMS, and it is kept per account.
 */
data class BalanceCheck(
    val way: Way, val number: String, val text: String = "",
    /** Short help shown under the button: what to do first if the number is not registered yet. */
    val note: String = "", val source: String = "",
) {
    enum class Way { SMS, CALL }

    /** Saved form for a person's own setting: "SMS|number|text" or "CALL|number". */
    fun encode(): String = if (way == Way.SMS) "SMS|$number|$text" else "CALL|$number"

    companion object {
        fun decode(s: String?): BalanceCheck? {
            val p = s?.split('|') ?: return null
            val n = p.getOrNull(1)?.let(::cleanNumber)?.ifBlank { null } ?: return null
            return when (p[0]) {
                "SMS" -> p.getOrNull(2)?.trim()?.ifBlank { null }?.let { BalanceCheck(Way.SMS, n, it) }
                "CALL" -> BalanceCheck(Way.CALL, n)
                else -> null
            }
        }

        /** Digits and a leading + only, so nothing else can ride along into the dialer or Messages. */
        fun cleanNumber(s: String): String {
            val t = s.trim()
            val digits = t.filter { it.isDigit() }
            return if (t.startsWith("+")) "+$digits" else digits
        }

        fun isValidNumber(s: String): Boolean = cleanNumber(s).trimStart('+').length in 5..15
    }
}

object BalanceChecks {
    private val byBank: Map<String, BalanceCheck> = mapOf(
        "HDFC" to BalanceCheck(
            BalanceCheck.Way.SMS, "7308080808", "I want to know my Balance",
            "Works once SMS banking is on: send Register, the last 4 of your Customer ID and of your account to the same number.",
            "hdfcbank.com account balance page",
        ),
        "SBI" to BalanceCheck(
            BalanceCheck.Way.SMS, "+919223766666", "BAL",
            "Works once you have sent REG and your account number to 07208933148.",
            "sbi.bank.in Quick missed call banking",
        ),
        "ICICI" to BalanceCheck(
            BalanceCheck.Way.SMS, "9215676766", "IBAL",
            "For an account that is not your main one, add a space and its last 6 digits.",
            "icici.bank.in SMS banking",
        ),
        "Kotak" to BalanceCheck(BalanceCheck.Way.CALL, "18002707300", note = "The balance comes back by SMS.", source = "kotak.bank.in Insta Balance"),
        "PNB" to BalanceCheck(BalanceCheck.Way.CALL, "18001802223", note = "A missed call: it hangs up and the balance comes by SMS.", source = "pnb.bank.in Missed call banking"),
        "BoB" to BalanceCheck(BalanceCheck.Way.CALL, "8468001155", note = "A missed call: it hangs up and the balance comes by SMS.", source = "bankofbaroda.bank.in Missed call service"),
        "Canara" to BalanceCheck(BalanceCheck.Way.CALL, "8886610360", note = "A missed call: it hangs up and the balance comes by SMS.", source = "canarabank.bank.in Missed call banking"),
    )

    /** The bank's own way, or null when its site gave none and the person has to set it once. */
    fun forBank(bank: String): BalanceCheck? = byBank.entries.firstOrNull { it.key.equals(bank.trim(), true) }?.value

    val banks: Set<String> get() = byBank.keys
}

/** A bank's reply to a balance enquiry: no money moved, only a balance. */
data class BalanceReply(val bank: String?, val last4: String?, val balance: Money)

object BalanceReplies {
    private val moved = Regex("""(?i)\b(debited|credited|spent|withdrawn|paid|sent|received|transferred|txn of|transaction of)\b""")
    private val limit = Regex("""(?i)\b(credit limit|avl\.? limit|available limit|card)\b""")

    /**
     * Reads a balance-only SMS ("Avl Bal for A/c XX2207 is INR 12,345.00"). Null when money moved (that is a
     * transaction, read by [SmsReader]) or when it speaks of a card limit.
     */
    fun read(sender: String, body: String): BalanceReply? {
        val t = body.replace(Regex("""\s+"""), " ").trim()
        if (moved.containsMatchIn(t) || limit.containsMatchIn(t)) return null
        val bal = SmsReader.balanceOf(t) ?: afterBalanceWord(t) ?: return null
        val bank = BankDirectory.bankFor(sender)?.short
        return BalanceReply(bank, SmsReader.last4(t), bal)
    }

    private val balWord = Regex("(?i)\\b(avl\\.?\\s*bal|available\\s+bal(?:ance)?|clear\\s+bal(?:ance)?|bal(?:ance)?)\\b")
    private val rupees = Regex("(?i)(?:rs\\.?|inr|\u20b9)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    /** "Available balance in A/c XX1188 as on 13-12-2026 is Rs 8,500.25": the first rupee amount after the word. */
    private fun afterBalanceWord(t: String): Money? {
        val w = balWord.find(t) ?: return null
        val m = rupees.find(t, w.range.last + 1) ?: return null
        return Money.parsePositive(m.groupValues[1].replace(",", ""))
    }
}
