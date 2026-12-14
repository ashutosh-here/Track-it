package app.trackit.core.insights

import app.trackit.core.categorise.PayeeKeys
import app.trackit.core.model.Money
import app.trackit.core.model.PaidFrom
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.YearMonth

/** One money item for the Insights summary. */
data class MoneyItem(
    val date: LocalDate,
    val amount: Money,
    val type: TxnType,
    val payee: String = "",
    val categoryId: Long? = null,
    /** Set when this item is money put into wealth by a repeating investment or a move into a holding (R7-6). */
    val invest: PaidFrom? = null,
)

data class PayeeTotal(val name: String, val count: Int, val total: Money, val categoryId: Long?)

/**
 * Insights for a period (R3-27): what was spent each month, the plain average over the full months, the share of
 * income kept, and where the money went by payee. Spends are expenses minus refunds; moves are left out.
 */
data class MonthSummary(
    val bars: List<Pair<YearMonth, Money>>,
    val average: Money,
    /** Share of income left after spending and after investing from the banks (R7-6), over the full months. */
    val savedPct: Int?,
    val payees: List<PayeeTotal>,
    /** Money flow over the whole period (R7-6). */
    val flow: MoneyFlow = MoneyFlow(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO),
) {
    companion object {
        fun of(items: List<MoneyItem>, from: LocalDate, today: LocalDate): MonthSummary {
            val inRange = items.filter { !it.date.isBefore(from) && !it.date.isAfter(today) }
            val first = YearMonth.from(from)
            val cur = YearMonth.from(today)
            val months = generateSequence(first) { it.plusMonths(1) }.takeWhile { !it.isAfter(cur) }.toList()
            val spent = HashMap<YearMonth, Long>()
            val income = HashMap<YearMonth, Long>()
            val invested = HashMap<YearMonth, Long>()
            for (i in inRange) {
                val m = YearMonth.from(i.date)
                if (i.invest == PaidFrom.BANK) { invested[m] = (invested[m] ?: 0) + i.amount.paise; continue }
                if (i.invest == PaidFrom.SALARY) continue
                when (i.type) {
                    TxnType.EXPENSE -> spent[m] = (spent[m] ?: 0) + i.amount.paise
                    TxnType.REFUND -> spent[m] = (spent[m] ?: 0) - i.amount.paise
                    TxnType.INCOME -> income[m] = (income[m] ?: 0) + i.amount.paise
                    else -> Unit
                }
            }
            val bars = months.map { it to Money((spent[it] ?: 0).coerceAtLeast(0)) }
            // The month under way is not yet a whole month, so the average uses the full ones when there are any.
            val full = months.filter { it != cur }.ifEmpty { months }
            val fullSpent = full.sumOf { (spent[it] ?: 0).coerceAtLeast(0) }
            val fullIncome = full.sumOf { income[it] ?: 0 }
            val average = Money(if (full.isEmpty()) 0 else Math.round(fullSpent.toDouble() / full.size))
            val fullInvested = full.sumOf { invested[it] ?: 0 }
            val saved = if (fullIncome > 0) Math.round((fullIncome - fullSpent - fullInvested) * 100.0 / fullIncome).toInt() else null
            val payees = inRange.filter { it.type == TxnType.EXPENSE && !PayeeKeys.isPlaceholder(it.payee) && it.payee.isNotBlank() }
                .groupBy { PayeeKeys.normaliseName(it.payee) ?: it.payee.lowercase().trim() }
                .map { (_, l) ->
                    val name = l.groupingBy { it.payee.trim() }.eachCount().maxByOrNull { it.value }!!.key
                    val cat = l.mapNotNull { it.categoryId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                    PayeeTotal(name, l.size, l.map { it.amount }.fold(Money.ZERO) { a, b -> a + b }, cat)
                }
                .sortedByDescending { it.total.paise }
            return MonthSummary(bars, average, saved, payees, MoneyFlow.of(inRange))
        }
    }
}

/**
 * R7-6: what came in, what was spent, what went into wealth from the banks and from salary, and what is left.
 * Left = came in − spent − invested from the banks. Money cut from salary was never part of the take-home, so it does
 * not reduce what is left, though it does count as invested.
 */
data class MoneyFlow(val cameIn: Money, val spent: Money, val investedFromBanks: Money, val cutFromSalary: Money) {
    val left: Money get() = cameIn - spent - investedFromBanks
    val invested: Money get() = investedFromBanks + cutFromSalary
    val leftPct: Int? get() = if (cameIn.paise > 0) Math.round(left.paise * 100.0 / cameIn.paise).toInt() else null

    companion object {
        fun of(items: List<MoneyItem>): MoneyFlow {
            var inc = 0L; var sp = 0L; var bank = 0L; var sal = 0L
            for (i in items) when {
                i.invest == PaidFrom.BANK -> bank += i.amount.paise
                i.invest == PaidFrom.SALARY -> sal += i.amount.paise
                i.type == TxnType.INCOME -> inc += i.amount.paise
                i.type == TxnType.EXPENSE -> sp += i.amount.paise
                i.type == TxnType.REFUND -> sp -= i.amount.paise
                else -> Unit
            }
            return MoneyFlow(Money(inc), Money(sp.coerceAtLeast(0)), Money(bank), Money(sal))
        }
    }
}
