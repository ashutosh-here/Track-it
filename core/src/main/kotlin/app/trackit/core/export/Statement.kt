package app.trackit.core.export

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import app.trackit.core.period.DateRange
import java.time.LocalDateTime

/** One transaction line in the PDF (EX-2). */
data class StatementLine(
    val at: LocalDateTime,
    val type: TxnType,
    val payee: String,
    val account: String,
    val category: String?,
    val categoryId: Long?,
    val tags: List<String>,
    val tagIds: Set<Long>,
    val note: String,
    val amount: Money,
    /** R7-6: money put into an investment from a bank. It is a move, but it comes off what is left. */
    val invest: Boolean = false,
)

data class StatementOptions(
    val range: DateRange,
    /** Only these categories, or all when empty. */
    val categoryIds: Set<Long> = emptySet(),
    /** Only transactions with at least one of these tags, or all when empty. */
    val tagIds: Set<Long> = emptySet(),
    val includeIncome: Boolean = true,
    val includeExpenses: Boolean = true,
    /** List transfers and card payments (never in the totals). */
    val includeMoves: Boolean = false,
)

data class CategoryTotal(val name: String, val count: Int, val amount: Money)

data class Statement(
    val range: DateRange,
    val spent: Money,
    val cameIn: Money,
    val leftOver: Money,
    val categories: List<CategoryTotal>,
    val lines: List<StatementLine>,
    val filters: List<String>,
    val invested: Money = Money.ZERO,
) {
    companion object {
        fun build(all: List<StatementLine>, o: StatementOptions, filterNames: List<String> = emptyList()): Statement {
            val lines = all.filter { l ->
                l.at.toLocalDate() in o.range &&
                    (o.categoryIds.isEmpty() || l.categoryId in o.categoryIds) &&
                    (o.tagIds.isEmpty() || l.tagIds.any { it in o.tagIds }) &&
                    when {
                        l.type == TxnType.INCOME -> o.includeIncome
                        l.type.isMove -> o.includeMoves
                        else -> o.includeExpenses
                    }
            }.sortedWith(compareByDescending<StatementLine> { it.at }.thenBy { it.payee })
            val spendLines = lines.filter { it.type == TxnType.EXPENSE || it.type == TxnType.REFUND }
            fun signed(l: StatementLine) = if (l.type == TxnType.REFUND) -l.amount.paise else l.amount.paise
            val spent = spendLines.sumOf(::signed)
            val cameIn = lines.filter { it.type == TxnType.INCOME }.sumOf { it.amount.paise }
            val cats = spendLines.groupBy { it.category ?: "No category" }
                .map { (name, ls) -> CategoryTotal(name, ls.count { it.type == TxnType.EXPENSE }, Money(ls.sumOf(::signed))) }
                .sortedByDescending { it.amount.paise }
            val invested = all.filter { it.invest && it.at.toLocalDate() in o.range }.sumOf { it.amount.paise }
            return Statement(o.range, Money(spent), Money(cameIn), Money(cameIn - spent - invested), cats, lines, filterNames, Money(invested))
        }
    }
}
