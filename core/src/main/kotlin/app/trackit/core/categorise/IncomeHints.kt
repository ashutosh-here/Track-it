package app.trackit.core.categorise

/**
 * First-sight hints for income, before the user has named a sender. A credit whose message says it is salary is
 * suggested as Salary; the user's own choice for that sender and account takes over afterwards (SM-13).
 */
object IncomeHints {
    private val salary = Regex("""(?i)(\bsalary\b|\bsal\s*(cr|credit|for)\b|\bpayroll\b|\bsal-[a-z]{3}\b)""")

    fun looksLikeSalary(body: String): Boolean = salary.containsMatchIn(body)

    private fun key(c: String) = c.lowercase().replace("&", " and ").replace(Regex("""[^a-z ]"""), " ").replace(Regex("""\s+"""), " ").trim()
    private val incomeCats = setOf("salary", "investment returns", "investment return", "returns", "interest", "cashback", "cash back",
        "credit", "dividend", "dividends", "income", "bonus", "rewards", "reward", "freelance", "rent received", "gift received")
    private val refundCats = setOf("refund", "refunds", "reversal")
    private val transferCats = setOf("account transfer", "self transfer", "transfer", "transfers", "own transfer", "atm", "cash withdrawal")
    private val cardBillCats = setOf("bill payment", "credit card payment", "card payment", "card bill")

    /** What an Axio credit is, by its category (R2-10). */
    fun axioCategory(category: String): CrKind = when (key(category)) {
        in incomeCats -> CrKind.INCOME
        in refundCats -> CrKind.REFUND
        in transferCats -> CrKind.TRANSFER
        in cardBillCats -> CrKind.CARD_BILL
        else -> CrKind.UNKNOWN
    }
}

enum class CrKind { INCOME, REFUND, TRANSFER, CARD_BILL, UNKNOWN }
