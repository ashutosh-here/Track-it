package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** One dated value of a holding. [added] is money put in on that date (WL-4, WL-6). */
data class ValuePoint(val holdingId: Long, val date: LocalDate, val value: Money, val added: Money = Money.ZERO)

data class GrowthSplit(val start: Money, val end: Money, val putIn: Money, val market: Money) {
    val change: Money get() = end - start
}

object WealthMath {
    /**
     * R13-6b: what [value] would be after [years] at the owner's own expected return of [bp] a year (1000 = 10%),
     * compounded yearly. Only for projections: it never changes a value or net worth.
     */
    fun project(value: Money, bp: Int?, years: Int): Money? {
        if (bp == null || years < 0) return null
        var v = java.math.BigDecimal(value.paise)
        val f = java.math.BigDecimal.ONE + java.math.BigDecimal(bp).movePointLeft(4)
        repeat(years) { v = v.multiply(f) }
        return Money(v.setScale(0, java.math.RoundingMode.HALF_UP).toLong())
    }

    /**
     * Money cannot grow before it is put in. When a holding was saved today with what was invested, and
     * older values were then recorded for it (or came from an import), the invested amount belongs at the
     * holding's earliest value, not on the day it was typed in. Without this, Market goes negative by the
     * whole invested amount (R3-31).
     */
    fun normalize(points: List<ValuePoint>): List<ValuePoint> =
        points.groupBy { it.holdingId }.flatMap { (_, l) ->
            val sorted = l.sortedBy { it.date }
            val first = sorted.first()
            if (first.added.paise != 0L || first.value.paise <= 0L) return@flatMap sorted
            val i = sorted.indexOfFirst { it.added.paise > 0L }
            if (i <= 0) return@flatMap sorted
            val moved = sorted[i].added
            sorted.mapIndexed { j, p ->
                when (j) { 0 -> p.copy(added = moved); i -> p.copy(added = Money.ZERO); else -> p }
            }
        }

    /** A date before any real one: a holding's opening value is placed here (R7-21). */
    val OPENING: LocalDate = LocalDate.of(1970, 1, 1)

    /**
     * R7-21: what a holding was worth when it was first entered is money the owner already had, not growth and not
     * money put in. Its first value is moved to [OPENING], so it counts at the start of every period, and nothing on
     * that first value counts as put in. Later contributions (a SIP instalment, a raise in the amount invested) and
     * later changes in value still count as put in and as market growth.
     */
    fun opening(points: List<ValuePoint>): List<ValuePoint> =
        normalize(points).groupBy { it.holdingId }.flatMap { (_, l) ->
            val sorted = l.sortedBy { it.date }
            sorted.mapIndexed { i, p -> if (i == 0) p.copy(date = OPENING, added = Money.ZERO) else p }
        }

    /**
     * R7-21: saved net worth points from [firstDay] on counted each holding at what it was worth that day, so a
     * holding entered later is missing from them. Each such point gets the holding's opening value instead. Points
     * before [firstDay] were rebuilt with every holding already at its opening value, so they are kept.
     */
    fun withOpenings(snapshots: List<Pair<LocalDate, Money>>, firstDay: LocalDate?, points: List<ValuePoint>): List<Pair<LocalDate, Money>> {
        if (points.isEmpty()) return snapshots
        val opened = opening(points)
        return snapshots.map { (d, v) ->
            if (firstDay != null && d.isBefore(firstDay)) d to v
            else {
                val raw = valuesOn(points, d).values.fold(Money.ZERO) { a, b -> a + b }
                val open = valuesOn(opened, d).values.fold(Money.ZERO) { a, b -> a + b }
                d to (v - raw + open)
            }
        }
    }

    /** The value of each holding on [date]: its latest point at or before that date. */
    fun valuesOn(points: List<ValuePoint>, date: LocalDate): Map<Long, Money> =
        points.filter { !it.date.isAfter(date) }.groupBy { it.holdingId }
            .mapValues { (_, l) -> l.maxBy { it.date }.value }

    /** Net worth on [date] = Σ holding values + included balances − loans (WL-1). */
    fun netWorthOn(points: List<ValuePoint>, date: LocalDate, balances: Money = Money.ZERO, loans: Money = Money.ZERO): Money =
        valuesOn(points, date).values.fold(Money.ZERO) { a, b -> a + b } + balances - loans

    /** Money put in between two dates, start exclusive, end inclusive. */
    fun putIn(points: List<ValuePoint>, from: LocalDate, to: LocalDate): Money =
        points.filter { it.date.isAfter(from) && !it.date.isAfter(to) }.fold(Money.ZERO) { a, p -> a + p.added }

    /** Splits the change between two dates into money put in and market growth (WL-7). */
    fun split(points: List<ValuePoint>, from: LocalDate, to: LocalDate): GrowthSplit {
        val s = netWorthOn(points, from)
        val e = netWorthOn(points, to)
        val p = putIn(points, from, to)
        return GrowthSplit(s, e, p, e - s - p)
    }

    /** A month-end series for charts, oldest first. */
    fun series(points: List<ValuePoint>, from: LocalDate, to: LocalDate): List<Pair<LocalDate, Money>> {
        val out = mutableListOf<Pair<LocalDate, Money>>()
        var d = from.withDayOfMonth(from.lengthOfMonth())
        while (d.isBefore(to)) { out += d to netWorthOn(points, d); d = d.plusMonths(1).let { it.withDayOfMonth(it.lengthOfMonth()) } }
        out += to to netWorthOn(points, to)
        return out
    }

    /** Months of essential spending that reachable money covers (WL-6). Null when spend is zero. */
    fun emergencyMonths(reachable: Money, monthlyEssential: Money): BigDecimal? {
        if (monthlyEssential.paise <= 0) return null
        return BigDecimal(reachable.paise).divide(BigDecimal(monthlyEssential.paise), 1, RoundingMode.DOWN)
    }

    /**
     * Estimated maturity value of a deposit (WL-8): quarterly compounding, as Indian banks use for FDs.
     * For a recurring deposit pass [monthly] and the value is the sum of each instalment compounded.
     */
    fun maturity(principal: Money, rateBp: Int, start: LocalDate, maturity: LocalDate, monthly: Money? = null): Money {
        val r = BigDecimal(rateBp).divide(BigDecimal(10_000), MathContext.DECIMAL64)
        val q = r.divide(BigDecimal(4), MathContext.DECIMAL64)
        fun grow(p: Long, from: LocalDate): BigDecimal {
            val days = ChronoUnit.DAYS.between(from, maturity).coerceAtLeast(0)
            val quarters = days.toDouble() / 91.25
            val factor = Math.pow(BigDecimal.ONE.add(q).toDouble(), quarters)
            return BigDecimal(p).multiply(BigDecimal(factor), MathContext.DECIMAL64)
        }
        if (monthly == null) return Money(grow(principal.paise, start).setScale(-2, RoundingMode.HALF_UP).toLong())
        var total = BigDecimal.ZERO
        var d = start
        while (d.isBefore(maturity)) { total = total.add(grow(monthly.paise, d)); d = d.plusMonths(1) }
        return Money(total.setScale(-2, RoundingMode.HALF_UP).toLong())
    }

    /** Share of [part] in [total], as a whole percent. */
    fun percent(part: Money, total: Money): Int = if (total.paise <= 0) 0 else Math.round(part.paise * 100.0 / total.paise).toInt()
}
