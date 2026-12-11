package app.trackit.core.plan

import app.trackit.core.model.Money
import java.time.LocalDate
import java.time.YearMonth

/** The plan that applies to a month (PL-1). Percentages are whole numbers that add up to 100. */
data class MonthPlan(
    val month: YearMonth,
    val income: Money,
    val cap: Money,
    val investPct: Int,
    val spendPct: Int,
    val keepPct: Int,
)

data class FreeToSpend(
    val cap: Money,
    val fixed: Money,
    val flexibleSpent: Money,
    val free: Money,
    val daysLeft: Int,
    val perDay: Money,
) {
    /** Flexible room for the month (cap − fixed). */
    val flexibleRoom: Money get() = cap - fixed
    /** Share of the flexible room already used, 0..1+ (for the gauge). */
    val usedFraction: Double get() = if (flexibleRoom.paise <= 0) 1.0 else flexibleSpent.paise.toDouble() / flexibleRoom.paise
}

/** A transaction as the plan maths sees it. */
data class SpendItem(
    val date: LocalDate,
    val amount: Money,
    val isRefund: Boolean,
    val countsInCap: Boolean,
    val isRecurringBill: Boolean,
    val categoryId: Long?,
)

object PlanMath {
    /** The plan for [month] is the newest plan at or before it (PL-1). */
    fun planFor(month: YearMonth, plans: List<MonthPlan>): MonthPlan? =
        plans.filter { it.month <= month }.maxByOrNull { it.month }

    /** Days left in the month, counting today (PL-3). */
    fun daysLeft(today: LocalDate): Int = today.lengthOfMonth() - today.dayOfMonth + 1

    /** Flexible spending in a month: expenses that count, minus refunds; repeating bills excluded (PL-2, RC-4). */
    fun flexibleSpent(items: Iterable<SpendItem>, month: YearMonth): Money {
        var total = 0L
        for (i in items) {
            if (YearMonth.from(i.date) != month) continue
            if (i.isRefund) { total -= i.amount.paise; continue }
            if (i.countsInCap && !i.isRecurringBill) total += i.amount.paise
        }
        return Money(total)
    }

    fun freeToSpend(cap: Money, fixedBills: Money, flexibleSpent: Money, today: LocalDate): FreeToSpend {
        val free = cap - fixedBills - flexibleSpent
        val days = daysLeft(today)
        val perDay = if (free.paise <= 0) Money.ZERO else Money(free.paise / days / 100 * 100)
        return FreeToSpend(cap, fixedBills, flexibleSpent, free, days, perDay)
    }

    /** Spent per category this month (expenses that count, minus refunds in that category). */
    fun spentByCategory(items: Iterable<SpendItem>, month: YearMonth): Map<Long, Money> {
        val out = HashMap<Long, Long>()
        for (i in items) {
            val c = i.categoryId ?: continue
            if (YearMonth.from(i.date) != month) continue
            if (i.isRefund) out[c] = (out[c] ?: 0) - i.amount.paise
            else if (i.countsInCap || i.isRecurringBill) out[c] = (out[c] ?: 0) + i.amount.paise
        }
        return out.mapValues { Money(it.value) }
    }

    /** Budget progress 0..1+; over budget when > 1 (PL-4). */
    fun progress(spent: Money, budget: Money): Double = if (budget.paise <= 0) 0.0 else spent.paise.toDouble() / budget.paise

    /** Splits an amount by whole percentages; the last part takes the rounding so parts add up exactly. */
    fun split(total: Money, percents: List<Int>): List<Money> {
        val parts = percents.dropLast(1).map { Money(total.paise * it / 100) }
        return parts + (total - Money(parts.sumOf { it.paise }))
    }

    /** Report weeks: 1–7, 8–14, 15–21, 22–28, 29–end (RP-1). */
    fun weekOf(date: LocalDate): Int = minOf((date.dayOfMonth - 1) / 7, 4)

    fun weekLabels(month: YearMonth): List<String> {
        val last = month.lengthOfMonth()
        return listOf("1–7", "8–14", "15–21", "22–28") + if (last > 28) listOf(if (last == 29) "29" else "29–$last") else emptyList()
    }
}
