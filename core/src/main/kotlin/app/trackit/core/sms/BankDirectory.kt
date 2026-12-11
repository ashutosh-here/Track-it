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

    fun bankFor(sender: String): Bank? {
        val h = header(sender)
        headers[h]?.let { return it }
        if (h.length < 4 || h.any { it.isDigit() } && h.count { it.isDigit() } > 3) return null
        // Fall back to a known header that shares its first five letters, e.g. HDFCBX → HDFC.
        return headers.entries.firstOrNull { it.key.take(5) == h.take(5) }?.value
    }

    /** A plausible commercial sender (letters only), even if unknown. */
    fun isCommercial(sender: String): Boolean {
        val h = header(sender)
        return h.length in 5..9 && h.all { it.isLetter() }
    }
}
