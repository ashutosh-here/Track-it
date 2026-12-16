package app.trackit.ui.screen

import app.trackit.core.model.Money
import app.trackit.data.planPaise
import app.trackit.core.model.TxnType
import app.trackit.data.TxnEntity
import java.time.LocalDate
import java.time.YearMonth

/** The month's budget ring on Home and Spends (R2-26, R2-28): spent, left, per day left, days left. */
data class BudgetView(val cap: Money?, val spent: Money, val cameIn: Money, val daysLeft: Int) {
    val left: Money? get() = cap?.let { it - spent }
    val fraction: Double get() = if (cap == null || cap.paise <= 0) 0.0 else spent.paise.toDouble() / cap.paise
    val perDay: Money? get() = left?.let { if (daysLeft <= 0 || it.isNegative) Money.ZERO else it.div(daysLeft) }
    val percentSpent: Int get() = (fraction * 100).toInt()
    val percentLeft: Int get() = maxOf(0, 100 - percentSpent)
    val percentPerDay: String get() = if (daysLeft <= 0) "0%" else "%.1f%%".format(percentLeft.toDouble() / daysLeft)

    companion object {
        /** Spends that count in the budget, less refunds; income is what came in. */
        fun of(cap: Money?, txns: List<TxnEntity>, month: YearMonth, today: LocalDate): BudgetView {
            var spent = 0L
            var came = 0L
            for (t in txns) when (t.type) {
                TxnType.EXPENSE -> if (t.countsInCap) spent += t.planPaise
                TxnType.REFUND -> spent -= t.amountPaise
                TxnType.INCOME -> came += t.amountPaise
                else -> Unit
            }
            val days = when {
                YearMonth.from(today) == month -> month.lengthOfMonth() - today.dayOfMonth + 1
                YearMonth.from(today).isBefore(month) -> month.lengthOfMonth()
                else -> 0
            }
            return BudgetView(cap, Money(maxOf(0, spent)), Money(came), days)
        }
    }
}
