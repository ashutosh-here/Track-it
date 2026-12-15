package app.trackit.core.sms

import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.model.Money
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

enum class Direction { DEBIT, CREDIT }

enum class Instrument { BANK, CREDIT_CARD, DEBIT_CARD, UPI, WALLET, AUTO_DEBIT, ATM }

enum class IgnoreReason { NOT_BANK, OTP, PROMO, FAILED, DUE, NO_TXN }

/** What a transaction alert says (SM-3). */
data class ParsedSms(
    val bank: Bank?,
    val direction: Direction,
    val amount: Money,
    val last4: String?,
    val payee: String?,
    val instrument: Instrument,
    val balance: Money?,
    val ref: String?,
    val date: LocalDate?,
    val refund: Boolean = false,
    /** A payment received towards a credit card bill (SM-11). */
    val cardPayment: Boolean = false,
    /** A bank debit that pays a credit card bill (SM-11). */
    val cardBill: Boolean = false,
    /** The message says the money moved between the user's own accounts (SM-8). */
    val ownTransfer: Boolean = false,
    /** The last four of the other account or card the message names, if any. */
    val otherLast4: String? = null,
    /** R9-2: no wording said debit or credit; read as a spend that always waits in Review. */
    val guessed: Boolean = false,
)

sealed interface SmsResult {
    data class Parsed(val sms: ParsedSms) : SmsResult
    data class Ignored(val reason: IgnoreReason) : SmsResult
}

/** Turns a bank SMS into a transaction, or says why it is not one (SM-2 … SM-4). */
object SmsReader {
    private val ws = Regex("""\s+""")
    private const val NUM = """(\d[\d,]*(?:\.\d{1,2})?)"""
    private const val CUR = """(?:rs\.?|inr|₹)"""

    private val otp = Regex("""(?i)\b(otp|one[- ]time password|verification code|passcode)\b|\bcode is\b""")
    private val doneVerb = Regex("""(?i)\b(debited|credited|spent|withdrawn|sent|paid|received|deposited|refunded)\b""")
    private val failed = Regex("""(?i)\b(declined|failed|unsuccessful|rejected|could not be|not been processed|insufficient (funds|balance|limit)|reversed|reversal)\b""")
    private val due = Regex("""(?i)(amt\.? due|amount due|min(imum)?\.? (amt|amount)|due date|\bis due\b|\bdue on\b|statement|reminder|will be debited|to be debited|scheduled|bill (of|for) .{0,30}generated|overdue|e-?statement|\bupcoming\b|\bpre-?debit\b|will be (charged|processed|deducted|paid))""")
    private val promo = Regex("""(?i)(pre-?approved|apply now|\bloan of\b|\boffer\b|cashback up ?to|\bwin\b|click here|limited period|lowest emi|upgrade your|exclusive|voucher|congratulations)""")

    private val cardPaymentRx = Regex("""(?i)(payment|amount)\s+of\s+$CUR\s*:?\s*$NUM\s+(has been\s+)?received\s+(towards|on|for|against)\s+.{0,40}\bcard\b|received\s+(a\s+)?payment\s+of\s+$CUR\s*:?\s*$NUM\s+(towards|on|for)\s+.{0,40}\bcard\b|thank you for (the |your )?payment of""")
    private val debitWords = Regex("""(?i)\b(debited|debit(?!\s+card)|spent|paid|sent|withdrawn|withdrawal|dr\b\.?|purchase(d)?|deducted|transferred(?! to your))|payment of.{0,40}success""")
    /** R9-1: "Txn Rs.45.00 On HDFC Bank Card …", "Txn of Rs.320 on …": a card or UPI spend with no verb. */
    private val txnSpend = Regex("""(?i)\btxn\.?\s*(?:of\s*|for\s*|amt\.?\s*:?\s*)?(?:rs\.?|inr|₹)\s*\d""")
    /** R9-2: a known bank's message with an amount and an ending, but these words mean it is not a spend. */
    private val notSpend = Regex("""(?i)\b(bal(ance)?|avl|available|statement|stmt|min(imum)?\s+(amt|amount)|total\s+(amt|amount)\s+due|due|bill\s+(generated|amount)|limit|reward|points|beneficiary|payee\s+added|kyc|password|\bpin\b|login|log-?in|e-?mail|update\s+your|request(ed)?|blocked|hotlisted|reissue(d)?|activated|enabled|disabled|registered|emi\s+conversion|loan|interest\s+rate)\b""")
    private val creditWords = Regex("""(?i)\b(credited|received|deposited|refunded|refund of|cr\b\.?|credit alert|added to)""")

    private val amountRx = Regex("""(?i)$CUR\s*:?\s*$NUM""")
    private val bareAmountRx = Regex("""(?i)(?:debited|credited|deducted)\s+(?:by|with|for)?\s*$NUM""")
    private val balanceRx = Regex("""(?i)(?:avl\.?\s*bal(?:ance)?|avail(?:able)?\.?\s*bal(?:ance)?|total avail\.?\s*bal|new bal(?:ance)?|updated balance|clear bal(?:ance)?|\bbal(?:ance)?\b)\s*(?:is|:|-|of)?\s*(?:$CUR)?\s*:?\s*$NUM""")
    private val refRx = Regex("""(?i)(?:ref(?:erence)?\s*(?:no\.?|number|#|:)?|refno|upi(?:\s*ref)?(?:\s*no\.?)?|txn\s*(?:id|no\.?)|utr(?:\s*no\.?)?|rrn)\s*[:.#-]?\s*(\d{6,})""")
    private val acctKw = Regex("""(?i)\b(acct|account|card|ac|cc)\b|\ba/?c(?=\b|[x*])""")
    private val acctToken = Regex("""(?i)^[\s:.#-]*(?:no\.?|number|ending(?:\s+(?:in|with))?|end(?:ing)?|xx)?[\s:.#-]*([0-9x*]{0,12}?)(\d{3,4})(?!\d)""")

    private val cardBillRx = Regex("""(?i)(towards|to|for)\s+(your\s+)?([a-z]+\s+){0,3}(credit\s*card|card\s*(no\.?|ending|xx|\*|\d)|cc\s*(no\.?|ending|xx|\*|\d))|credit\s*card\s*(bill|payment|dues)|\bcc\s*(bill|payment|pymt)\b|card\s*bill\s*payment""")
    private val ownRx = Regex("""(?i)\bown\s+(a/?c|acct|account|\w+\s+a/?c)|\bself[- ]?transfer\b|\bto\s+self\b|\bbetween your accounts\b""")
    // R8-1: "AutoPay (E-mandate) Success! For NETFLIX Txn Amt:INR649.00" says nothing like "debited", yet money left.
    private const val MANDATE = """(?:auto\s?pay|e-?mandate|mandate|standing instruction|\bsi\b|recurring (?:payment|txn|transaction|charge))"""
    private const val DONE = """(?:success(?:ful(?:ly)?)?|executed|processed)"""
    private val mandateDone = Regex("""(?i)\b$MANDATE.{0,80}?\b$DONE\b|\b$DONE\b.{0,40}\b$MANDATE""")
    /** A mandate being set up, changed or cancelled moves no money. */
    private val mandateSetup = Regex("""(?i)\b$MANDATE.{0,60}?\b(regist(?:ered|ration)(?!\s+(?:mobile|number|no|email|e-mail))|created|set ?up|activated|revoked|cancell?ed|modified|paused|resumed|deactivated)\b|\b(registration|cancellation|revocation|modification)\b.{0,30}\b$MANDATE""")
    private val txnAmt = Regex("""(?i)\btxn\.?\s*amt\b|\btransaction amount\b|\bamount debited\b""")
    /** "Bank CC 4417" or "CC XX4417": a credit card (R8-2). */
    private val ccRx = Regex("""(?i)\bcc\s*(?:no\.?|ending|xx|\*|\d)""")
    private val mandatePayee = Regex("""(?i)\b(?:for|towards|to|merchant:?)\s+([A-Za-z][A-Za-z0-9&'.\- ]{1,40}?)\s+(?=(?:txn|amt|rs\.?|inr|₹|of|via|dt|on)\b|₹)""")
    private val autoDebit = Regex("""(?i)\b(nach|e-?mandate|si|standing instruction|auto[- ]?debit|autopay|ecs|mandate)\b""")

    // Payee patterns, strongest first.
    private val upiSlash = Regex("""(?i)upi/p2[ma]/\d+/([^/\n]+?)(?:/|\s{2,}|\s+(?:not you\b|-|on\b)|$)""")
    private val upiRefSlash = Regex("""(?i)upi/\d{6,}/([A-Za-z][^/\s.]*(?: [A-Za-z][^/\s.]*)*)""")
    private val upiName = Regex("""(?i)upi[/-]([A-Za-z][A-Za-z0-9 &.]{1,40}?)\s+on\b""")
    private val neft = Regex("""(?i)\b(?:neft|imps|rtgs)[ -]?cr-[A-Z0-9]+-([^-]+?)(?:-|$)""")
    private val nach = Regex("""(?i)\b(?:nach|ecs)[- ]?(?:dr)?[- ]+([A-Za-z][A-Za-z0-9 &.]{1,40}?)(?=\.|\s+avl|\s+on\b|$)""")
    private val toPayee = Regex("""(?i)\b(?:at|to|towards|trf to|info:?)\s+([A-Za-z][A-Za-z0-9&'.*@_\- ]{1,48}?)(?=\s+(?:on|via|ref|refno|from|using|avl|upi|txn|is|has|for|dt|date|thru|through|not)\b|[.;,(]|\s+\d|$)""")
    private val onPayee = Regex("""(?i)\d{1,2}[-/][A-Za-z]{3}[-/]\d{2,4}\s+on\s+([A-Za-z][A-Za-z0-9&' ]{1,40}?)\s*\.""")
    private val semiPayee = Regex(""";\s*([A-Za-z][A-Za-z0-9 &.'-]{1,40}?)\s+credited""")
    private val fromPayee = Regex("""(?i)\bfrom\s+([A-Za-z][A-Za-z0-9&'.@_\- ]{1,48}?)(?=\s+(?:on|via|ref|upi|txn|is|to|in|into)\b|[.;,(]|\s+\d|$)""")
    private val byPayee = Regex("""(?i)\bby\s+([A-Za-z][A-Za-z0-9&' ]{1,40}?)\s+on\b""")

    private val notPayee = Regex("""(?i)^(your|you|a/?c|ac|acct|account|vpa|the|bank|card|beneficiary|mob bk|ur|upi|queries|query|more|details|help)\b""")

    fun read(sender: String, body: String, received: LocalDate? = null): SmsResult {
        val bank = BankDirectory.bankFor(sender)
        val t = ws.replace(body, " ").trim()
        if (bank == null && !looksLikeAlert(t)) return SmsResult.Ignored(IgnoreReason.NOT_BANK)
        // Bank footers often say "never share your OTP", so an OTP only counts when nothing was actually moved.
        if (otp.containsMatchIn(t) && !doneVerb.containsMatchIn(t)) return SmsResult.Ignored(IgnoreReason.OTP)
        // "Reversal credited to your card" is money back (a refund), not a failed payment (R3-2).
        val reversalCredit = Regex("""(?i)\brevers(al|ed)\b""").containsMatchIn(t) && Regex("""(?i)\b(credited|refunded)\b""").containsMatchIn(t) &&
            !Regex("""(?i)\b(declined|failed|unsuccessful|rejected)\b""").containsMatchIn(t)
        if (failed.containsMatchIn(t) && !reversalCredit) return SmsResult.Ignored(IgnoreReason.FAILED)

        val cardPay = cardPaymentRx.containsMatchIn(t)
        if (due.containsMatchIn(t) && !cardPay) return SmsResult.Ignored(IgnoreReason.DUE)
        // R8-1: a mandate that ran ("Success", "executed") is money out; one being set up or cancelled is nothing.
        val mandate = mandateDone.find(t)
        if (mandate != null && mandateSetup.containsMatchIn(t) && !txnAmt.containsMatchIn(t) && !debitWords.containsMatchIn(t)) return SmsResult.Ignored(IgnoreReason.NO_TXN)
        // R9-3: adding a payee moves no money, though it says "added to … for up to Rs".
        if (Regex("""(?i)\b(beneficiary|payee)\b.{0,60}\b(added|registered|activated|approved)\b""").containsMatchIn(t) && !debitWords.containsMatchIn(t)) return SmsResult.Ignored(IgnoreReason.NO_TXN)
        val dir: Direction = if (cardPay) Direction.CREDIT else {
            val d = listOfNotNull(debitWords.find(t)?.range?.first, mandate?.range?.first, txnSpend.find(t)?.range?.first).minOrNull()
            val c = creditWords.find(t)?.range?.first
            when {
                d == null && c == null -> {
                    if (promo.containsMatchIn(t)) return SmsResult.Ignored(IgnoreReason.PROMO)
                    return guess(bank, t, received) ?: SmsResult.Ignored(IgnoreReason.NO_TXN)
                }
                c == null -> Direction.DEBIT
                d == null -> Direction.CREDIT
                d < c -> Direction.DEBIT
                else -> Direction.CREDIT
            }
        }
        if (promo.containsMatchIn(t) && !Regex("""(?i)\b(a/?c|acct|account|card)\b""").containsMatchIn(t)) return SmsResult.Ignored(IgnoreReason.PROMO)

        val amount = amount(t) ?: return SmsResult.Ignored(IgnoreReason.NO_TXN)
        val lower = t.lowercase()
        var refund = dir == Direction.CREDIT && Regex("""\brefund|\brevers(al|ed)\b|\bchargeback\b""").containsMatchIn(lower)
        val vpa = PayeeKeys.findVpa(t)
        val cardBill = dir == Direction.DEBIT && !cardPay && cardBillRx.containsMatchIn(t) && Regex("""(?i)\b(a/?c|acct|account|upi|neft|imps)\b|a/c""").containsMatchIn(t)
        val instrument = when {
            cardBill -> if (vpa != null || Regex("""(?i)\bupi\b""").containsMatchIn(t)) Instrument.UPI else Instrument.BANK
            bank?.wallet == true || Regex("""(?i)\bwallet\b|paytm balance|amazon pay balance""").containsMatchIn(t) -> Instrument.WALLET
            cardPay || "credit card" in lower || bank?.cardOnly == true -> Instrument.CREDIT_CARD
            ccRx.containsMatchIn(t) && !Regex("""(?i)\b(a/?c|acct|account)\b""").containsMatchIn(t) -> Instrument.CREDIT_CARD
            "debit card" in lower -> Instrument.DEBIT_CARD
            // R9-1: UPI paid from "HDFC Bank Card 4417" is a RuPay credit card on UPI, not the bank account.
            cardTail.containsMatchIn(t) && (vpa != null || Regex("""(?i)\bupi\b""").containsMatchIn(t)) && !Regex("""(?i)\b(a/?c|acct|account)\b""").containsMatchIn(t) -> Instrument.CREDIT_CARD
            // A mandate on a card, with no account named, charges that card (R8-2).
            autoDebit.containsMatchIn(t) && Regex("""(?i)\bcard\b""").containsMatchIn(t) && !Regex("""(?i)\b(a/?c|acct|account)\b""").containsMatchIn(t) -> Instrument.CREDIT_CARD
            autoDebit.containsMatchIn(t) -> Instrument.AUTO_DEBIT
            Regex("""(?i)\batm\b|withdrawn|cash withdrawal""").containsMatchIn(t) -> Instrument.ATM
            Regex("""(?i)\bupi\b|\bvpa\b""").containsMatchIn(t) || vpa != null -> Instrument.UPI
            Regex("""(?i)\bcard\b""").containsMatchIn(t) && !Regex("""(?i)\b(a/?c|acct|account)\b""").containsMatchIn(t) -> Instrument.CREDIT_CARD
            else -> Instrument.BANK
        }
        // A credit to a credit card is never income (R3-2): a refund or reversal, or else a bill payment.
        val cardCredit = dir == Direction.CREDIT && instrument == Instrument.CREDIT_CARD
        val cardPayment = cardPay || (cardCredit && !refund)
        val payee = when {
            cardPayment || cardBill -> "Credit card bill"
            instrument == Instrument.ATM -> "ATM cash"
            mandate != null -> mandatePayee.findAll(t).firstNotNullOfOrNull { clean(it.groupValues[1]) } ?: payee(t, dir, vpa)
            autoDebit.containsMatchIn(t) && dir == Direction.DEBIT -> payee(t, dir, vpa) ?: mandatePayee.findAll(t).firstNotNullOfOrNull { clean(it.groupValues[1]) }
            else -> payee(t, dir, vpa)
        }
        return SmsResult.Parsed(
            ParsedSms(
                bank = bank, direction = dir, amount = amount, last4 = last4(t), payee = payee, instrument = instrument,
                balance = balance(t), ref = refRx.find(t)?.groupValues?.get(1), date = date(t, received),
                refund = refund, cardPayment = cardPayment, cardBill = cardBill,
                ownTransfer = ownRx.containsMatchIn(t), otherLast4 = otherLast4(t, cardBill),
            ),
        )
    }

    private val cardTail = Regex("""(?i)\bcard\s*(?:no\.?|ending(?:\s+(?:in|with))?|xx+|\*+)?\s*[x*]*\d{4}(?!\d)""")
    private val tailRx = Regex("""(?i)(?:\b(?:a/?c|acct|account|card|cc)\b|\ba/c)[\s:.#-]*(?:no\.?|number|ending(?:\s+(?:in|with))?|xx+|\*+)?[\s:.#-]*[x*]*\d{3,4}(?!\d)""")

    /**
     * R9-2: a known bank's message that names an amount and an account or card ending, with no word that says
     * debit or credit, is read as a likely spend. It never posts by itself: it waits in Review with a notification,
     * so a new wording is seen instead of being skipped in silence. Balance, bill, reward and account-service
     * messages stay out.
     */
    private fun guess(bank: Bank?, t: String, received: LocalDate?): SmsResult? {
        if (bank == null) return null
        if (notSpend.containsMatchIn(t)) return null
        if (!tailRx.containsMatchIn(t)) return null
        val m = amountRx.find(t) ?: return null
        val amount = money(m.groupValues[1]) ?: return null
        val vpa = PayeeKeys.findVpa(t)
        val instrument = when {
            "credit card" in t.lowercase() || bank.cardOnly || cardTail.containsMatchIn(t) || ccRx.containsMatchIn(t) -> Instrument.CREDIT_CARD
            "debit card" in t.lowercase() -> Instrument.DEBIT_CARD
            Regex("""(?i)\bupi\b""").containsMatchIn(t) || vpa != null -> Instrument.UPI
            else -> Instrument.BANK
        }
        return SmsResult.Parsed(
            ParsedSms(
                bank = bank, direction = Direction.DEBIT, amount = amount, last4 = last4(t), payee = payee(t, Direction.DEBIT, vpa),
                instrument = instrument, balance = null, ref = refRx.find(t)?.groupValues?.get(1), date = date(t, received), guessed = true,
            ),
        )
    }

    private fun looksLikeAlert(t: String): Boolean =
        amountRx.containsMatchIn(t) && acctKw.containsMatchIn(t) && (debitWords.containsMatchIn(t) || creditWords.containsMatchIn(t))

    private fun money(s: String): Money? = Money.parsePositive(s.replace(",", ""))

    private fun amount(t: String): Money? {
        for (m in amountRx.findAll(t)) {
            val before = t.substring(maxOf(0, m.range.first - 24), m.range.first).lowercase()
            if (Regex("""bal|limit|due|outstanding""").containsMatchIn(before)) continue
            money(m.groupValues[1])?.let { return it }
        }
        return bareAmountRx.find(t)?.let { money(it.groupValues[1]) }
    }

    /** R6-4: the balance a message states, for a balance-only reply. */
    fun balanceOf(t: String): Money? = balance(t)

    private fun balance(t: String): Money? {
        for (m in balanceRx.findAll(t)) {
            val s = m.value.lowercase()
            if ("limit" in s) continue
            return money(m.groupValues[1]) ?: continue
        }
        return null
    }

    fun last4(t: String): String? {
        for (m in acctKw.findAll(t)) {
            val rest = t.substring(m.range.last + 1).take(30)
            val tok = acctToken.find(rest) ?: continue
            // A number right after the keyword must be a card or account tail, not an amount or date.
            val after = rest.getOrNull(tok.range.last + 1)
            if (after != null && (after == '.' && rest.getOrNull(tok.range.last + 2)?.isDigit() == true || after == ',' || after == '/' || after == '-' && rest.getOrNull(tok.range.last + 2)?.isDigit() == true)) continue
            return tok.groupValues[2]
        }
        return null
    }

    /** Every account or card tail in the message, in order. */
    fun allLast4(t: String): List<String> {
        val out = ArrayList<String>()
        for (m in acctKw.findAll(t)) {
            val rest = t.substring(m.range.last + 1).take(30)
            val tok = acctToken.find(rest) ?: continue
            val after = rest.getOrNull(tok.range.last + 1)
            if (after != null && (after == '.' && rest.getOrNull(tok.range.last + 2)?.isDigit() == true || after == ',' || after == '/' || after == '-' && rest.getOrNull(tok.range.last + 2)?.isDigit() == true)) continue
            if (tok.groupValues[2] !in out) out += tok.groupValues[2]
        }
        return out
    }

    private fun otherLast4(t: String, cardBill: Boolean): String? {
        if (cardBill) {
            val i = Regex("""(?i)card|\bcc\b""").findAll(t).lastOrNull()?.range?.first ?: return null
            return allLast4(t.substring(i)).firstOrNull()
        }
        return allLast4(t).getOrNull(1)
    }

    private fun clean(p: String?): String? {
        if (p == null) return null
        var s = p.trim().trimEnd('.', '-', ',', '*', ' ')
        s = s.replace(Regex("""(?i)^(vpa|info:?)\s+"""), "")
        if (s.length < 2 || notPayee.containsMatchIn(s)) return null
        return s
    }

    private fun payee(t: String, dir: Direction, vpa: String?): String? {
        if (vpa != null) return vpa
        val tries = buildList {
            add(upiSlash); add(upiRefSlash); add(neft); add(nach); add(semiPayee); add(upiName)
            if (dir == Direction.DEBIT) { add(toPayee); add(onPayee) } else { add(fromPayee); add(byPayee) }
        }
        for (rx in tries) for (m in rx.findAll(t)) clean(m.groupValues[1])?.let { return it }
        return null
    }

    private val dateFormats: List<DateTimeFormatter> = listOf(
        "dd-MM-yy", "dd/MM/yy", "dd-MM-yyyy", "dd/MM/yyyy", "dd-MMM-yy", "dd-MMM-yyyy", "ddMMMyy", "dd MMM yy", "dd MMM yyyy", "yyyy-MM-dd", "yyyy:MM:dd",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH) }
    private val dateRx = Regex("""(?i)\b(\d{4}[-:]\d{2}[-:]\d{2}|\d{2}[-/]\d{2}[-/]\d{2,4}|\d{2}[- ]?[a-z]{3}[- ]?\d{2,4})\b""")

    /**
     * The transaction date in the message, if it is a real date near [received]. A date the message labels as its own
     * ("Dt:15/12/2026", "Date 15-12-26") is believed up to a year back, so an old alert sent again keeps its date (R8-4).
     */
    fun date(t: String, received: LocalDate?): LocalDate? {
        for (m in dateRx.findAll(t)) {
            val s = m.value
            val labelled = Regex("""(?i)\b(dt|date|dated)\s*[:.\-]?\s*$""").containsMatchIn(t.substring(maxOf(0, m.range.first - 8), m.range.first))
            for (f in dateFormats) {
                val d = runCatching { LocalDate.parse(s, f) }.getOrNull() ?: continue
                val earliest = received?.minusDays(if (labelled) 400 else 10)
                if (received == null || (!d.isBefore(earliest) && !d.isAfter(received.plusDays(1)))) return d
            }
        }
        // R9-1: "On 15-12" gives day and month only; the year is the one that puts it nearest before the message.
        if (received != null) dayMonthRx.find(t)?.let { m ->
            val day = m.groupValues[1].toInt(); val month = m.groupValues[2].toInt()
            val d = runCatching { LocalDate.of(received.year, month, day) }.getOrNull()
                ?.let { if (it.isAfter(received.plusDays(1))) it.minusYears(1) else it } ?: return null
            if (!d.isBefore(received.minusDays(10))) return d
        }
        return null
    }
    private val dayMonthRx = Regex("""(?i)\bon\s+(\d{1,2})[-/](\d{1,2})(?![-/]?\d)""")

    /** Identifies one message so it is never imported twice (SM-5). */
    fun hash(sender: String, body: String, receivedMillis: Long): String {
        val minute = receivedMillis / 60_000
        val bytes = MessageDigest.getInstance("SHA-256").digest("${BankDirectory.header(sender)}\n${body.trim()}\n$minute".toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

/** Pairs a debit from one own account with a credit to another as a transfer (SM-8). */
object TransferPairing {
    fun isPair(debitAmount: Money, debitAt: Long, creditAmount: Money, creditAt: Long, differentAccounts: Boolean): Boolean =
        differentAccounts && debitAmount == creditAmount && kotlin.math.abs(debitAt - creditAt) <= 24 * 60 * 60 * 1000L
}
