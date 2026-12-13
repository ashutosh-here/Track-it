package app.trackit.core.insights

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.math.roundToLong

/** One spend for the Insights analysis (R5-9). [paise] is positive for a spend and negative for a refund. */
data class SpendItem(val at: LocalDateTime, val paise: Long, val payee: String, val categoryId: Long?)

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
     * [now] is the category's spend in the month; [pace] is the same scaled to a whole month when the month is under
     * way (else equal to [now]); [usual] is the average of the full months before it.
     */
    data class Trend(val categoryId: Long?, val now: Long, val usual: Long, val months: List<Pair<YearMonth, Long>>, val pace: Long = now) {
        /** Percent above (positive) or below the usual month, by pace. Null when there is no usual yet. */
        val changePct: Int? get() = if (usual <= 0) null else ((pace - usual) * 100.0 / usual).roundToLong().toInt()
    }

    /**
     * Each category's spend in [cur] against its usual month, the average of the [back] full months before it.
     * When [cur] is the month under way, give [dayOfMonth]: the spend so far is scaled to a whole month for the
     * comparison only, so the 13th is not read as "down 60%".
     */
    fun trends(items: List<SpendItem>, cur: YearMonth, back: Int = 3, dayOfMonth: Int? = null): List<Trend> {
        val months = (back downTo 1).map { cur.minusMonths(it.toLong()) } + cur
        return items.groupBy { it.categoryId }.map { (cat, l) ->
            val per = months.map { m -> m to l.filter { YearMonth.from(it.at) == m }.sumOf { it.paise }.coerceAtLeast(0) }
            val past = per.dropLast(1).map { it.second }
            val now = per.last().second
            val usual = if (past.all { it == 0L }) 0 else past.average().roundToLong()
            val pace = if (dayOfMonth != null && dayOfMonth in 1 until cur.lengthOfMonth()) (now * cur.lengthOfMonth().toDouble() / dayOfMonth).roundToLong() else now
            Trend(cat, now, usual, per, pace)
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
    data class Pace(val spent: Long, val budget: Long, val day: Int, val daysInMonth: Int) {
        /** What would have been spent by today at an even pace through the month. */
        val expectedByNow: Long get() = (budget.toDouble() * day / daysInMonth).roundToLong()
        /** Where the month ends if the rest goes like the days so far. */
        val projected: Long get() = if (day <= 0) spent else (spent.toDouble() * daysInMonth / day).roundToLong()
        val left: Long get() = budget - spent
        val perDayLeft: Long get() = (daysInMonth - day + 1).let { d -> if (d <= 0 || left <= 0) 0 else (left.toDouble() / d).roundToLong() }
        val ahead: Boolean get() = spent > expectedByNow
    }

    fun pace(items: List<SpendItem>, month: YearMonth, today: LocalDate, budget: Long): Pace {
        val spent = items.filter { YearMonth.from(it.at) == month && !it.at.toLocalDate().isAfter(today) }.sumOf { it.paise }.coerceAtLeast(0)
        val day = if (YearMonth.from(today) == month) today.dayOfMonth else month.lengthOfMonth()
        return Pace(spent, budget, day, month.lengthOfMonth())
    }

    // ---- Helpers ----
    private fun topCategory(l: List<SpendItem>): Long? = l.filter { it.categoryId != null }.groupBy { it.categoryId }.maxByOrNull { (_, v) -> v.sumOf { it.paise } }?.key

    fun payees(l: List<SpendItem>): List<Pair<String, Long>> = l.filter { it.payee.isNotBlank() }.groupBy { it.payee.trim() }
        .map { (k, v) -> k to v.sumOf { it.paise } }.filter { it.second > 0 }.sortedByDescending { it.second }
}

