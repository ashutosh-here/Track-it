package app.trackit.core.categorise

/** How a remembered choice is matched to a new transaction, strongest first (AC-2). */
enum class MatchKind {
    VPA, NAME, TEXT,

    /** A credit's sender together with the account it arrives in (SM-13). */
    SOURCE,
}

data class PayeeKey(val kind: MatchKind, val key: String)

/** Derives the keys that identify who a transaction was paid to or received from. */
object PayeeKeys {
    // A UPI ID: handle@bank, where the part after @ has no dot (that would be an email address).
    private val vpa = Regex("""(?<![A-Za-z0-9.\-_@])([A-Za-z0-9][A-Za-z0-9.\-_]{1,255}@[A-Za-z][A-Za-z0-9]{1,63})(?![A-Za-z0-9@]|\.[A-Za-z])""")
    private val legal = Regex("""\b(pvt|private|ltd|limited|llp|inc|india|co)\b\.?""")
    private val orderish = Regex("""\*.*$""")
    private val digitsWords = Regex("""\b[a-z]*\d[a-z\d]*\b""")
    private val nonWord = Regex("""[^a-z ]""")
    private val spaces = Regex("""\s+""")

    private val placeholders = setOf("cash spent", "cash", "upi", "neft", "imps", "rtgs", "atm", "transfer", "payment", "na", "n a",
        "unknown", "other", "others", "e", "pos", "debit", "credit", "misc", "ach", "nach", "ecs")

    /** A place that names nobody: "CASH SPENT", "UPI", "NEFT", blank, a single letter (R2-13). */
    fun isPlaceholder(place: String?): Boolean {
        val s = place?.lowercase()?.replace(Regex("""[^a-z ]"""), " ")?.replace(Regex("""\s+"""), " ")?.trim() ?: return true
        return s.length < 2 || s in placeholders
    }

    fun findVpa(text: String?): String? = text?.let { vpa.find(it)?.groupValues?.get(1)?.lowercase() }

    /** "SWIGGY*ORDER 8842" → "swiggy"; "ZEPTO MARKETPLACE PVT LTD" → "zepto marketplace". */
    fun normaliseName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        if (findVpa(name) != null && name.trim().contains('@')) return null
        var s = name.lowercase().replace("&", " and ")
        s = orderish.replace(s, " ")
        s = nonWord.replace(s.replace('_', ' ').replace('.', ' ').replace('-', ' '), " ")
        s = digitsWords.replace(s, " ")
        s = legal.replace(s, " ")
        s = spaces.replace(s, " ").trim()
        return s.takeIf { it.length >= 2 }
    }

    private val amount = Regex("""(?i)(?:rs\.?|inr|₹)\s*[\d,]+(?:\.\d+)?""")
    private val anyNumber = Regex("""\d[\d,./:-]*""")
    private val month = Regex("""(?i)\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b""")

    /** The fixed wording of an SMS: amounts, numbers and dates replaced, case and spacing folded. */
    fun textTemplate(body: String?): String? {
        if (body.isNullOrBlank()) return null
        var s = amount.replace(body, " # ")
        s = anyNumber.replace(s, " # ")
        s = month.replace(s, " # ")
        s = spaces.replace(s.lowercase(), " ").trim()
        return s.takeIf { it.length >= 8 }
    }

    /** "acme technologies|12": salary and other income is recognised by sender and account (SM-13). */
    fun sourceKey(payee: String?, accountId: Long?): PayeeKey? {
        if (accountId == null) return null
        val n = findVpa(payee) ?: normaliseName(payee) ?: return null
        return PayeeKey(MatchKind.SOURCE, "$n|$accountId")
    }

    /** Every key for a transaction, strongest first. */
    fun keysFor(payee: String?, extraText: String? = null, smsBody: String? = null): List<PayeeKey> {
        val out = mutableListOf<PayeeKey>()
        if (isPlaceholder(payee) && smsBody.isNullOrBlank() && findVpa(extraText) == null) return out
        (findVpa(payee) ?: findVpa(extraText) ?: findVpa(smsBody))?.let { out += PayeeKey(MatchKind.VPA, it) }
        if (!isPlaceholder(payee)) normaliseName(payee)?.let { out += PayeeKey(MatchKind.NAME, it) }
        textTemplate(smsBody)?.let { out += PayeeKey(MatchKind.TEXT, it) }
        return out
    }
}
