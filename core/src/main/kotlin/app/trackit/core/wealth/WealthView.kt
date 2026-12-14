package app.trackit.core.wealth

import app.trackit.core.model.Money
import app.trackit.core.period.DateRange
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

/** What the wealth screen needs to know about one holding. [group] is a display label such as "Market". */
data class HoldingInfo(
    val id: Long,
    val name: String,
    val type: String,
    val group: String,
    val reachable: Boolean,
    val invested: Money,
)

/** One holding over a period (WL-6, WL-9). [gain] is the value now minus the money put in overall. */
data class HoldingLine(
    val info: HoldingInfo,
    val start: Money,
    val end: Money,
    val share: Int,
) {
    val change: Money get() = end - start
    val gain: Money get() = end - info.invested
}

data class GroupShare(val group: String, val value: Money, val share: Int)

/**
 * Emergency money (WL-6). The target is [targetMonths] × [monthly], or a rupee amount the owner set (R7-22), which wins
 * when given.
 */
data class Emergency(val reachable: Money, val monthly: Money, val targetMonths: Int, val targetAmount: Money? = null) {
    val target: Money get() = targetAmount ?: (monthly * targetMonths)
    val byAmount: Boolean get() = targetAmount != null
    /** Months covered, rounded down to one decimal; null when monthly spending is unknown. */
    val months: BigDecimal? get() = WealthMath.emergencyMonths(reachable, monthly)
    val covered: Boolean get() = target.paise > 0 && reachable >= target
    val fraction: Double get() = if (target.paise <= 0) 0.0 else (reachable.paise.toDouble() / target.paise).coerceIn(0.0, 1.0)
}

/** The wealth screen for one period: net worth at both ends, the change split, allocation and every holding. */
data class WealthView(
    val range: DateRange,
    val start: Money,
    val end: Money,
    val putIn: Money,
    val lines: List<HoldingLine>,
    val groups: List<GroupShare>,
    val balances: Money,
    val emergency: Emergency,
) {
    val change: Money get() = end - start
    val market: Money get() = change - putIn

    companion object {
        /** Group order on screen. */
        val GROUP_ORDER = listOf("Market", "Cash and deposits", "Retirement", "Other")

        /**
         * Builds the view. Values come from dated snapshots: the start of the period is the latest value on or
         * before the day before [range] starts, so a holding added during the period starts from zero.
         * [balances] are today's account balances the user counts in net worth; with no history they are the
         * same at both ends and sit in "Cash and deposits" (WL-1).
         */
        fun of(
            holdings: List<HoldingInfo>,
            points: List<ValuePoint>,
            range: DateRange,
            balances: Money = Money.ZERO,
            reachableBalances: Money = balances,
            monthlyEssential: Money = Money.ZERO,
            targetMonths: Int = 6,
        ): WealthView {
            val live = holdings.associateBy { it.id }
            val pts = WealthMath.opening(points.filter { it.holdingId in live })
            val before = range.from.minusDays(1)
            val startVals = WealthMath.valuesOn(pts, before)
            val endVals = WealthMath.valuesOn(pts, range.to)
            val end = endVals.values.fold(Money.ZERO) { a, b -> a + b } + balances
            val start = startVals.values.fold(Money.ZERO) { a, b -> a + b } + balances
            val lines = holdings.map { h ->
                val e = endVals[h.id] ?: Money.ZERO
                HoldingLine(h, startVals[h.id] ?: Money.ZERO, e, WealthMath.percent(e, end))
            }.filter { !it.end.isZero || !it.start.isZero }.sortedByDescending { it.end }
            val byGroup = LinkedHashMap<String, Money>()
            GROUP_ORDER.forEach { byGroup[it] = Money.ZERO }
            lines.forEach { l -> byGroup[l.info.group] = (byGroup[l.info.group] ?: Money.ZERO) + l.end }
            if (balances.paise > 0) byGroup["Cash and deposits"] = byGroup.getValue("Cash and deposits") + balances
            val positive = byGroup.values.filter { it.paise > 0 }.fold(Money.ZERO) { a, b -> a + b }
            val groups = byGroup.filter { it.value.paise > 0 }.map { (g, v) -> GroupShare(g, v, WealthMath.percent(v, positive)) }
            val reachable = lines.filter { it.info.reachable }.fold(Money.ZERO) { a, l -> a + l.end } + reachableBalances.coerceAtLeastZero()
            return WealthView(
                range, start, end, WealthMath.putIn(pts, before, range.to), lines, groups, balances,
                Emergency(reachable, monthlyEssential, targetMonths),
            )
        }

        private fun Money.coerceAtLeastZero() = if (paise < 0) Money.ZERO else this

        /** Plain average monthly spending over the [months] full months before [today] (WL-6). */
        fun averageMonthlySpend(spendByMonth: Map<YearMonth, Money>, today: LocalDate, months: Int = 3): Money {
            val cur = YearMonth.from(today)
            val total = (1..months).fold(Money.ZERO) { a, i -> a + (spendByMonth[cur.minusMonths(i.toLong())] ?: Money.ZERO) }
            val counted = (1..months).count { spendByMonth.containsKey(cur.minusMonths(it.toLong())) }
            return if (counted == 0) Money.ZERO else total.div(counted)
        }
    }
}

/** Growth over a window (WL-7): worth and money put in month by month, and growth by type. */
data class GrowthView(
    val split: GrowthSplit,
    val worth: List<Pair<LocalDate, Money>>,
    val putInLine: List<Pair<LocalDate, Money>>,
    val byType: List<Pair<String, Int>>,
) {
    companion object {
        fun of(holdings: List<HoldingInfo>, points: List<ValuePoint>, from: LocalDate, to: LocalDate): GrowthView {
            val live = holdings.associateBy { it.id }
            val pts = WealthMath.opening(points.filter { it.holdingId in live })
            val split = WealthMath.split(pts, from, to)
            val worth = WealthMath.series(pts, from, to)
            val putInLine = worth.map { (d, _) -> d to (split.start + WealthMath.putIn(pts, from, d)) }
            val byType = holdings.groupBy { it.type }.mapNotNull { (type, hs) ->
                val ids = hs.map { it.id }.toSet()
                val sub = pts.filter { it.holdingId in ids }
                val s = WealthMath.split(sub, from, to)
                val base = s.start + s.putIn
                if (base.paise <= 0) null else type to Math.round(s.market.paise * 100.0 / base.paise).toInt()
            }.sortedByDescending { it.second }
            return GrowthView(split, worth, putInLine, byType)
        }
    }
}
