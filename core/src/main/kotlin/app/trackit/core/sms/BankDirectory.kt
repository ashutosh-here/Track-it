package app.trackit.core.sms

/** A bank, card issuer or wallet that sends transaction alerts (SM-2). */
data class Bank(val name: String, val short: String, val wallet: Boolean = false, val cardOnly: Boolean = false)

/** Maps Indian commercial SMS headers (the 6 letters in `AX-HDFCBK-S`) to banks. */
object BankDirectory {
    private val HDFC = Bank("HDFC Bank", "HDFC")
    private val SBI = Bank("State Bank of India", "SBI")
    private val SBI_CARD = Bank("SBI Card", "SBI Card", cardOnly = true)
    private val ICICI = Bank("ICICI Bank", "ICICI")
    private val AXIS = Bank("Axis Bank", "Axis")
    private val KOTAK = Bank("Kotak Mahindra Bank", "Kotak")
    private val UNION = Bank("Union Bank of India", "Union Bank")
    private val BOB = Bank("Bank of Baroda", "BoB")
    private val PNB = Bank("Punjab National Bank", "PNB")
    private val CANARA = Bank("Canara Bank", "Canara")
    private val INDUSIND = Bank("IndusInd Bank", "IndusInd")
    private val YES = Bank("Yes Bank", "Yes Bank")
    private val IDFC = Bank("IDFC First Bank", "IDFC First")
    private val AU = Bank("AU Small Finance Bank", "AU")
    private val FEDERAL = Bank("Federal Bank", "Federal")
    private val IDBI = Bank("IDBI Bank", "IDBI")
    private val BOI = Bank("Bank of India", "BOI")
    private val CENTRAL = Bank("Central Bank of India", "Central Bank")
    private val INDIAN = Bank("Indian Bank", "Indian Bank")
    private val RBL = Bank("RBL Bank", "RBL")
    private val SC = Bank("Standard Chartered", "StanChart")
    private val AMEX = Bank("American Express", "Amex", cardOnly = true)
    private val ONECARD = Bank("OneCard", "OneCard", cardOnly = true)
    private val PAYTM = Bank("Paytm", "Paytm", wallet = true)
    private val AMAZON = Bank("Amazon Pay", "Amazon Pay", wallet = true)
    private val PHONEPE = Bank("PhonePe", "PhonePe", wallet = true)
    private val MOBIKWIK = Bank("MobiKwik", "MobiKwik", wallet = true)

    private val headers: Map<String, Bank> = mapOf(
        "HDFCBK" to HDFC, "HDFCBN" to HDFC, "HDFCCC" to HDFC,
        "SBIINB" to SBI, "SBIUPI" to SBI, "ATMSBI" to SBI, "CBSSBI" to SBI, "SBIPSG" to SBI, "SBISMS" to SBI, "SBYONO" to SBI,
        "SBICRD" to SBI_CARD, "SBICAR" to SBI_CARD,
        "ICICIB" to ICICI, "ICICIT" to ICICI, "ICICIO" to ICICI,
        "AXISBK" to AXIS, "AXISCC" to AXIS, "AXISBN" to AXIS,
        "KOTAKB" to KOTAK, "KOTAKM" to KOTAK, "KMBLTD" to KOTAK,
        "UNIONB" to UNION, "UBOIND" to UNION,
        "BOBTXN" to BOB, "BOBSMS" to BOB, "BOBCRD" to BOB,
        "PNBSMS" to PNB, "PUNBNK" to PNB,
        "CANBNK" to CANARA, "CANARA" to CANARA,
        "INDUSB" to INDUSIND, "INDUSL" to INDUSIND,
        "YESBNK" to YES, "YESBKS" to YES,
        "IDFCFB" to IDFC, "IDFCBK" to IDFC,
        "AUBANK" to AU, "AUSFBL" to AU,
        "FEDBNK" to FEDERAL, "FEDBKM" to FEDERAL,
        "IDBIBK" to IDBI, "BOIIND" to BOI, "CENTBK" to CENTRAL, "INDBNK" to INDIAN, "RBLBNK" to RBL, "RBLCRD" to RBL,
        "SCBANK" to SC, "AMEXIN" to AMEX, "ONECRD" to ONECARD,
        "PAYTMB" to PAYTM, "IPAYTM" to PAYTM, "PYTMPB" to PAYTM,
        "AMAZON" to AMAZON, "AMZNPY" to AMAZON, "APAYIN" to AMAZON,
        "PHONPE" to PHONEPE, "MOBIKW" to MOBIKWIK,
    )

    /** Every bank the app knows, for the sender list in setup. */
    val all: List<Bank> = headers.values.distinct()

    private val prefix = Regex("""^[A-Z0-9]{2}-""")
    private val suffix = Regex("""-[A-Z]$""")

    /** `AX-HDFCBK-S` → `HDFCBK`; a phone number stays as it is. */
    fun header(sender: String): String {
        val s = sender.trim().uppercase()
        return suffix.replace(prefix.replace(s, ""), "")
    }

    /**
     * The bank behind a sender, from the known list only (R2-1). An unknown header is never guessed into a bank:
     * "SWIGGY", "ANGELO" or "JIOPAY" stay unknown and are shown under "Other senders", off by default.
     */
    fun bankFor(sender: String): Bank? = headers[header(sender)]

    /** Senders that send money-looking messages but are not banks, cards or wallets (R2-1). */
    private val nonBankWords = listOf("ANGEL", "JIO", "SWIGGY", "ZOMATO", "DHAN", "FCSLTD", "ZEPTO", "BLINKIT", "OLA", "UBER",
        "GROWW", "ZERODH", "UPSTOX", "CRED", "FLPKRT", "FLIPKT", "MYNTRA", "AIRTEL", "VODA", "BSNL", "IRCTC", "MAKEMT")

    /** True for a sender that is known not to be a bank, card issuer or wallet. */
    fun isNonBank(sender: String): Boolean {
        val h = header(sender)
        return headers[h] == null && nonBankWords.any { h.startsWith(it) || h.contains(it) }
    }

    private val aliases: List<Pair<Regex, Bank>> by lazy {
        fun r(p: String) = Regex("""(?i)\b(?:$p)\b""")
        listOf(
            r("sbi\\s*card") to SBI_CARD, r("state\\s*bank|sbi") to SBI, r("central\\s*bank") to CENTRAL,
            r("hdfc") to HDFC, r("icici") to ICICI, r("axis") to AXIS, r("kotak|kmbl") to KOTAK,
            r("union\\s*bank|ubi") to UNION, r("bank\\s*of\\s*baroda|bob") to BOB, r("punjab\\s*national|pnb") to PNB,
            r("canara") to CANARA, r("indusind") to INDUSIND, r("yes\\s*bank") to YES, r("idfc") to IDFC,
            r("au(?:\\s*small\\s*finance)?(?:\\s*bank)?|aubank") to AU, r("federal") to FEDERAL, r("idbi") to IDBI,
            r("bank\\s*of\\s*india|boi") to BOI, r("indian\\s*bank") to INDIAN,
            r("rbl") to RBL, r("standard\\s*chartered|stanchart|scb") to SC, r("amex|american\\s*express") to AMEX,
            r("onecard|one\\s*card") to ONECARD, r("paytm") to PAYTM, r("amazon\\s*pay") to AMAZON, r("phone\\s*pe") to PHONEPE,
            r("mobikwik") to MOBIKWIK,
        )
    }

    /** "HDFC credit 1234", "State Bank of India" or "AU Small Finance Bank" → that bank; null for anything else. */
    fun bankNamed(text: String): Bank? {
        val t = text.trim()
        if (t.isEmpty()) return null
        return aliases.firstOrNull { it.first.containsMatchIn(t) }?.second
    }

    /** A plausible commercial sender (letters only), even if unknown. */
    fun isCommercial(sender: String): Boolean {
        val h = header(sender)
        return h.length in 5..9 && h.all { it.isLetter() }
    }
}
