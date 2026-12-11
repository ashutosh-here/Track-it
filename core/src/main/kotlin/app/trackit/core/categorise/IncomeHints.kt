package app.trackit.core.categorise

/**
 * First-sight hints for income, before the user has named a sender. A credit whose message says it is salary is
 * suggested as Salary; the user's own choice for that sender and account takes over afterwards (SM-13).
 */
object IncomeHints {
    private val salary = Regex("""(?i)(\bsalary\b|\bsal\s*(cr|credit|for)\b|\bpayroll\b|\bsal-[a-z]{3}\b)""")

    fun looksLikeSalary(body: String): Boolean = salary.containsMatchIn(body)
}
