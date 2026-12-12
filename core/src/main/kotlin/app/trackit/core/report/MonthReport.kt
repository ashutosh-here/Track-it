package app.trackit.core.report

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.plan.PlanMath
import java.time.LocalDate
import java.time.YearMonth

/** A transaction as the monthly report sees it. */
data class ReportItem(val date: LocalDate, val amount: Money, val type: TxnType, val categoryId: Long?)

/**
 * One month's report (RP-1, RP-2): income, invested, spent and left over with their shares of income,
 * spending by week against the cap, and the top categories. Moves between own accounts and card bill
 * payments count as neither spending nor income.
 */
data class MonthReport(
    val month: YearMonth,
    val income: Money,
    val invested: Money,
    val spent: Money,
    val leftOver: Money,
    val weeks: List<Money>,
    val weekLabels: List<String>,
    val cap: Money?,
    val topCategories: List<Pair<Long?, Money>>,
) {
    private fun pct(m: Money) = if (income.paise <= 0) 0 else Math.round(m.paise * 100.0 / income.paise).toInt()
    val investedPct get() = pct(invested)
    val spentPct get() = pct(spent)
    val leftPct get() = if (income.paise <= 0 || leftOver.paise <= 0) 0 else (100 - investedPct - spentPct).coerceAtLeast(0)
    /** What was kept: pay not spent, so invested or left in the bank (RP-2). */
    val kept: Money get() = (income - spent).let { if (it.paise < 0) Money.ZERO else it }
    val keptPct: Int get() = if (income.paise <= 0) 0 else (100 - spentPct).coerceIn(0, 100)
    /** Invested beyond what the month's pay left after spending, so it came from money already saved. */
    val fromSavings: Money get() = (invested + spent - income).let { if (it.paise < 0 || income.paise <= 0) Money.ZERO else it }
    /** Positive when under the cap, negative when over. */
    val underCap: Money? get() = cap?.let { it - spent }

    companion object {
        fun of(month: YearMonth, items: List<ReportItem>, invested: Money, cap: Money?, plannedIncome: Money? = null, top: Int = 6): MonthReport {
            val inMonth = items.filter { YearMonth.from(it.date) == month }
            fun sum(t: TxnType) = inMonth.filter { it.type == t }.fold(Money.ZERO) { a, i -> a + i.amount }
            val earned = sum(TxnType.INCOME)
            val income = if (earned.paise > 0) earned else plannedIncome ?: Money.ZERO
            val spent = (sum(TxnType.EXPENSE) - sum(TxnType.REFUND)).let { if (it.paise < 0) Money.ZERO else it }
            val left = (income - invested - spent).let { if (it.paise < 0) Money.ZERO else it }
            val labels = PlanMath.weekLabels(month)
            val weeks = MutableList(labels.size) { Money.ZERO }
            inMonth.forEach { i ->
                val w = PlanMath.weekOf(i.date)
                when (i.type) {
                    TxnType.EXPENSE -> weeks[w] = weeks[w] + i.amount
                    TxnType.REFUND -> weeks[w] = weeks[w] - i.amount
                    else -> Unit
                }
            }
            val byCat = LinkedHashMap<Long?, Money>()
            inMonth.forEach { i ->
                when (i.type) {
                    TxnType.EXPENSE -> byCat[i.categoryId] = (byCat[i.categoryId] ?: Money.ZERO) + i.amount
                    TxnType.REFUND -> byCat[i.categoryId] = (byCat[i.categoryId] ?: Money.ZERO) - i.amount
                    else -> Unit
                }
            }
            return MonthReport(
                month, income, invested, spent, left,
                weeks.map { if (it.paise < 0) Money.ZERO else it }, labels, cap,
                byCat.filter { it.value.paise > 0 }.toList().sortedByDescending { it.second }.take(top),
            )
        }
    }
}
