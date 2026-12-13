package app.trackit.core.insights

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.roundToLong

/**
 * One spend for the Insights analysis (R5-9). [paise] is positive for a spend and negative for a refund.
 * [fixed] marks a cost paid once a month (rent, a bill, a subscription, a repeating item): R6-2 never stretches it.
 */
data class SpendItem(val at: LocalDateTime, val paise: Long, val payee: String, val categoryId: Long?, val fixed: Boolean = false)

/** R5-9: the deeper Insights. Every figure here is drawn as a chart that can be tapped. Pure, so it is tested on the JVM. */
object Analysis {
    // ---- Weekdays and weekends ----
    data class DayStat(val day: DayOfWeek, val total: Long, val count: Int, val days: Int, val topCategory: Long?) {
        /** Average spent on one such day, counting the days with no spend too. */
        val perDay: Long get() = if (days == 0) 0 else (total.toDouble() / days).roundToLong()
    }
    data class WeekSplit(val weekdayPerDay: Long, val weekendPerDay: Long, val weekdayTotal: Long, val weekendTotal: Long) {
        /** How much more (positive) or less a weekend day costs than a weekday, in percent. Null without weekday spends. */
        val weekendMorePct: Int? get() = if (weekdayPerDay <= 0) null else ((weekendPerDay - weekdayPerDay) * 100.0 / weekdayPerDay).roundToLong().toInt()
    }

    private fun isWeekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY

    fun byWeekday(items: List<SpendItem>, from: LocalDate, to: LocalDate): List<DayStat> {
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.groupingBy { it.dayOfWeek }.eachCount()
        val inRange = items.filter { !it.at.toLocalDate().isBefore(from) && !it.at.toLocalDate().isAfter(to) }
        return DayOfWeek.entries.map { d ->
            val l = inRange.filter { it.at.dayOfWeek == d }
            DayStat(d, l.sumOf { it.paise }.coerceAtLeast(0), l.count { it.paise > 0 }, days[d] ?: 0, topCategory(l))
        }
    }

    fun weekSplit(stats: List<DayStat>): WeekSplit {
        val wd = stats.filter { !isWeekend(it.day) }; val we = stats.filter { isWeekend(it.day) }
        fun per(l: List<DayStat>) = l.sumOf { it.days }.let { n -> if (n == 0) 0 else (l.sumOf { it.total }.toDouble() / n).roundToLong() }
        return WeekSplit(per(wd), per(we), wd.sumOf { it.total }, we.sumOf { it.total })
    }

    // ---- Time of day ----
    enum class DayPart(val label: String, val hours: String) {
        MORNING("Morning", "5 AM to noon"), AFTERNOON("Afternoon", "noon to 5 PM"), EVENING("Evening", "5 PM to 10 PM"), NIGHT("Night", "10 PM to 5 AM");
        companion object {
            fun of(hour: Int) = when (hour) { in 5..11 -> MORNING; in 12..16 -> AFTERNOON; in 17..21 -> EVENING; else -> NIGHT }
        }
    }
    data class PartStat(val part: DayPart, val total: Long, val count: Int, val sharePct: Int, val topPayees: List<Pair<String, Long>>)

    /** Items whose time is exactly midnight are left out: an import with a date and no time lands there. */
    fun byDayPart(items: List<SpendItem>): List<PartStat> {
        val timed = items.filter { !(it.at.hour == 0 && it.at.minute == 0 && it.at.second == 0) }
        val all = timed.sumOf { it.paise }.coerceAtLeast(1)
        return DayPart.entries.map { p ->
            val l = timed.filter { DayPart.of(it.at.hour) == p }
            val t = l.sumOf { it.paise }.coerceAtLeast(0)
            PartStat(p, t, l.count { it.paise > 0 }, (t * 100.0 / all).roundToLong().toInt(), payees(l).take(3))
        }
    }

    /** How many items were left out of [byDayPart] for having no time of day. */
    fun untimed(items: List<SpendItem>) = items.count { it.at.hour == 0 && it.at.minute == 0 && it.at.second == 0 }

    // ---- Categories: this month against the usual ----
    /**
     * [now] is the category's spend in the month; [usual] is the average of the full months before it.
     * [compareTo] is what [now] is held against: the usual whole month for a finished month or a fixed cost that is
     * already paid, and for day-to-day spends in the month under way the usual amount by this day of the month
     * (R6-2). Null when there is nothing fair to compare yet, such as a fixed cost not paid so far this month.
     * [fixed] says the category is a cost paid once a month. [byDay] is set while the month is under way.
     */
    data class Trend(
        val categoryId: Long?, val now: Long, val usual: Long, val months: List<Pair<YearMonth, Long>>,
        val compareTo: Long? = usual.takeIf { it > 0 }, val fixed: Boolean = false, val byDay: Int? = null,
    ) {
        /** Percent above (positive) or below [compareTo]. Null when there is nothing to compare. */
        val changePct: Int? get() = compareTo?.takeIf { it > 0 }?.let { c -> ((now - c) * 100.0 / c).roundToLong().toInt() }
    }

    /**
     * Categories whose cost is paid once a month (R6-2): any item marked [SpendItem.fixed], or a category with exactly
     * one spend in each of the [back] months before [cur] (rent or a subscription that came in through an import).
     */
    fun fixedCategories(items: List<SpendItem>, cur: YearMonth, back: Int = 3): Set<Long?> {
        val marked = items.filter { it.fixed }.map { it.categoryId }.toSet()
        val past = (1..back).map { cur.minusMonths(it.toLong()) }
        val regular = items.filter { it.paise > 0 }.groupBy { it.categoryId }.filter { (k, l) ->
            k != null && past.all { m -> l.count { YearMonth.from(it.at) == m } == 1 }
        }.keys
        return marked + regular
    }

    /** What was spent in [m] up to and including [day] (capped at the month's length). */
    private fun upTo(l: List<SpendItem>, m: YearMonth, day: Int): Long {
        val d = minOf(day, m.lengthOfMonth())
        return l.filter { YearMonth.from(it.at) == m && it.at.dayOfMonth <= d }.sumOf { it.paise }.coerceAtLeast(0)
    }

    /**
     * Each category's spend in [cur] against its usual month, the average of the [back] full months before it.
     * When [cur] is the month under way, give [dayOfMonth]. Nothing is stretched to a whole month (R6-2):
     * a day-to-day category is held against what it usually costs by this day of the month, and a fixed cost
     * (rent, a bill, a subscription) is counted once, against its usual month, as soon as it is paid.
     */
    fun trends(items: List<SpendItem>, cur: YearMonth, back: Int = 3, dayOfMonth: Int? = null): List<Trend> {
        val months = (back downTo 1).map { cur.minusMonths(it.toLong()) } + cur
        val fixedCats = fixedCategories(items, cur, back)
        val underWay = dayOfMonth != null && dayOfMonth in 1 until cur.lengthOfMonth()
        return items.groupBy { it.categoryId }.map { (cat, l) ->
            val per = months.map { m -> m to l.filter { YearMonth.from(it.at) == m }.sumOf { it.paise }.coerceAtLeast(0) }
            val pastMonths = months.dropLast(1)
            val past = per.dropLast(1).map { it.second }
            val now = per.last().second
            val usual = if (past.all { it == 0L }) 0 else past.average().roundToLong()
            val fixed = cat in fixedCats
            val compareTo: Long? = when {
                usual <= 0 -> null
                !underWay -> usual
                fixed -> if (now > 0) usual else null
                else -> pastMonths.map { upTo(l, it, dayOfMonth!!) }.average().roundToLong().takeIf { it > 0 }
            }
            Trend(cat, now, usual, per, compareTo, fixed, if (underWay) dayOfMonth else null)
        }.filter { it.now > 0 || it.usual > 0 }.sortedByDescending { maxOf(it.now, it.usual) }
    }

    // ---- Which categories go together ----
    data class Together(val a: Long, val b: Long, val days: Int, val ofDays: Int)

    /** Pairs of categories spent on the same day, most days first. [minDays] keeps out chance pairs. */
    fun together(items: List<SpendItem>, minDays: Int = 3, top: Int = 4): List<Together> {
        val byDay = items.filter { it.paise > 0 && it.categoryId != null }.groupBy { it.at.toLocalDate() }.mapValues { (_, l) -> l.mapNotNull { it.categoryId }.toSortedSet() }
        val pairs = HashMap<Pair<Long, Long>, Int>()
        val catDays = HashMap<Long, Int>()
        for (cats in byDay.values) {
            cats.forEach { catDays[it] = (catDays[it] ?: 0) + 1 }
            val l = cats.toList()
            for (i in l.indices) for (j in i + 1 until l.size) { val k = l[i] to l[j]; pairs[k] = (pairs[k] ?: 0) + 1 }
        }
        return pairs.filter { it.value >= minDays }.map { (k, n) -> Together(k.first, k.second, n, minOf(catDays[k.first] ?: n, catDays[k.second] ?: n)) }
            .sortedWith(compareByDescending<Together> { it.days.toDouble() / it.ofDays }.thenByDescending { it.days }).take(top)
    }

    // ---- This month against the budget ----
    /**
     * [projected] is where the month is likely to end (R6-2): fixed costs counted once, at what was paid or their
     * usual amount if not paid yet, plus day-to-day spends so far and what they usually add after this day.
     * [fixedPaid] and [fixedDue] split the fixed part, so an even pace leaves them out.
     */
    data class Pace(
        val spent: Long, val budget: Long, val day: Int, val daysInMonth: Int,
        val projected: Long = if (day <= 0) spent else (spent.toDouble() * daysInMonth / day).roundToLong(),
        val fixedPaid: Long = 0, val fixedDue: Long = 0,
    ) {
        /** What would have been spent by today: fixed costs paid so far, plus the rest of the budget at an even pace. */
        val expectedByNow: Long get() = fixedPaid + ((budget - fixedPaid - fixedDue).coerceAtLeast(0).toDouble() * day / daysInMonth).roundToLong()
        val left: Long get() = budget - spent
        val perDayLeft: Long get() = (daysInMonth - day + 1).let { d -> if (d <= 0) 0 else (left - fixedDue).let { f -> if (f <= 0) 0 else (f.toDouble() / d).roundToLong() } }
        val ahead: Boolean get() = projected > budget
    }

    fun pace(items: List<SpendItem>, month: YearMonth, today: LocalDate, budget: Long, back: Int = 3): Pace {
        val inMonth = items.filter { YearMonth.from(it.at) == month && !it.at.toLocalDate().isAfter(today) }
        val spent = inMonth.sumOf { it.paise }.coerceAtLeast(0)
        val len = month.lengthOfMonth()
        val day = if (YearMonth.from(today) == month) today.dayOfMonth else len
        if (day >= len) return Pace(spent, budget, day, len, spent)
        val fixedCats = fixedCategories(items, month, back)
        val pastMonths = (1..back).map { month.minusMonths(it.toLong()) }
        var projected = 0L; var fixedPaid = 0L; var fixedDue = 0L
        for ((cat, l) in items.groupBy { it.categoryId }) {
            val now = l.filter { it in inMonth }.sumOf { it.paise }.coerceAtLeast(0)
            val history = pastMonths.map { m -> l.filter { YearMonth.from(it.at) == m }.sumOf { it.paise }.coerceAtLeast(0) }
            val hasHistory = history.any { it > 0 }
            if (cat in fixedCats) {
                val usual = if (hasHistory) history.average().roundToLong() else 0
                fixedPaid += now
                if (now == 0L) fixedDue += usual
                projected += maxOf(now, usual)
            } else {
                val rest = if (hasHistory) pastMonths.map { m -> (l.filter { YearMonth.from(it.at) == m }.sumOf { it.paise } - upTo(l, m, day)).coerceAtLeast(0) }.average().roundToLong()
                else (now.toDouble() * (len - day) / day).roundToLong()
                projected += now + rest
            }
        }
        return Pace(spent, budget, day, len, projected, fixedPaid, fixedDue)
    }

    // ---- Helpers ----
    private fun topCategory(l: List<SpendItem>): Long? = l.filter { it.categoryId != null }.groupBy { it.categoryId }.maxByOrNull { (_, v) -> v.sumOf { it.paise } }?.key

    fun payees(l: List<SpendItem>): List<Pair<String, Long>> = l.filter { it.payee.isNotBlank() }.groupBy { it.payee.trim() }
        .map { (k, v) -> k to v.sumOf { it.paise } }.filter { it.second > 0 }.sortedByDescending { it.second }
}

