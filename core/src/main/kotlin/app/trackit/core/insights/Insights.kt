package app.trackit.core.insights

import app.trackit.core.format.Rupees
import app.trackit.core.model.Money
import app.trackit.core.model.sum
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A saved transaction as the duplicate check sees it. */
data class DupCandidate(val id: Long, val accountId: Long?, val amount: Money, val atMillis: Long, val expense: Boolean)

/**
 * R2-14: an SMS or an auto-posted repeat is the same money as a saved transaction on the same account with the same
 * amount within [windowDays] days. The closest in time wins.
 */
object DuplicateGuard {
    const val WINDOW_DAYS = 2L
    private const val DAY = 86_400_000L

    fun find(accountId: Long?, amount: Money, atMillis: Long, expense: Boolean, candidates: List<DupCandidate>, exclude: Set<Long> = emptySet()): DupCandidate? =
        candidates.asSequence()
            .filter { it.id !in exclude && it.amount == amount && it.expense == expense }
            .filter { accountId == null || it.accountId == null || it.accountId == accountId }
            .filter { abs(it.atMillis - atMillis) <= WINDOW_DAYS * DAY }
            .minByOrNull { abs(it.atMillis - atMillis) }

    fun window(atMillis: Long): LongRange = (atMillis - WINDOW_DAYS * DAY)..(atMillis + WINDOW_DAYS * DAY)
}

/** One movement of the Cash wallet: [delta] is positive when cash comes in (R2-5). */
data class CashMove(val delta: Money)

object CashWallet {
    /** Opening balance plus every cash movement since it was set. */
    fun balance(opening: Money, moves: List<CashMove>): Money = opening + moves.map { it.delta }.sum()
}

enum class PartKind { ACCOUNT, CASH, HOLDING, CARD_DUE }

/** Where a net-worth number came from (R2-6). */
enum class PartSource { SMS, HAND, HOLDING, COMPUTED, NONE }

data class NetWorthPart(val name: String, val kind: PartKind, val amount: Money?, val source: PartSource, val asOf: LocalDate?, val group: String = "", val ref: Long? = null, val bank: String = "") {
    /** Card dues are owed, so they take away. */
    val signed: Money get() = when {
        amount == null -> Money.ZERO
        kind == PartKind.CARD_DUE -> -amount
        else -> amount
    }
}

object NetWorth {
    fun total(parts: List<NetWorthPart>): Money = parts.map { it.signed }.sum()

    /** Parts with a known amount first, largest first; "No balance yet" parts last. */
    fun ordered(parts: List<NetWorthPart>): List<NetWorthPart> =
        parts.sortedWith(compareBy<NetWorthPart> { it.amount == null }.thenByDescending { it.signed.paise })
}

/** Growth from the daily net-worth snapshots (R2-7). */
data class SnapshotGrowth(val enough: Boolean, val from: LocalDate?, val start: Money?, val end: Money?, val series: List<Pair<LocalDate, Money>>) {
    val change: Money? get() = if (enough && start != null && end != null) end - start else null
    val percent: Int? get() = if (!enough || start == null || end == null || start.paise <= 0) null else Math.round((end.paise - start.paise) * 100.0 / start.paise).toInt()

    /** "+4.1%" for hidden wealth (R2-25), or null when there is not enough history. */
    fun percentText(): String? {
        if (!enough || start == null || end == null || start.paise <= 0) return null
        val p = (end.paise - start.paise) * 100.0 / start.paise
        return (if (p < 0) "−" else "+") + String.format(java.util.Locale.ENGLISH, "%.1f%%", kotlin.math.abs(p))
    }

    /** How long the history covers: "3 weeks", "6 months". */
    fun windowText(): String {
        val a = series.firstOrNull()?.first ?: return ""
        val b = series.last().first
        val months = ChronoUnit.MONTHS.between(a, b.plusDays(3))
        if (months >= 1) return if (months == 1L) "1 month" else "$months months"
        val weeks = maxOf(1, ChronoUnit.DAYS.between(a, b) / 7)
        return if (weeks == 1L) "1 week" else "$weeks weeks"
    }

    companion object {
        const val MIN_DAYS = 14L

        /** [window] is how far back to look; null means all time. */
        fun of(snapshots: List<Pair<LocalDate, Money>>, today: LocalDate, window: Long? = null): SnapshotGrowth {
            val from = window?.let { today.minusDays(it) }
            val pts = snapshots.filter { from == null || !it.first.isBefore(from) }.filter { !it.first.isAfter(today) }.sortedBy { it.first }
            if (pts.size < 2) return SnapshotGrowth(false, pts.firstOrNull()?.first, null, null, pts)
            val span = ChronoUnit.DAYS.between(pts.first().first, pts.last().first)
            if (span < MIN_DAYS) return SnapshotGrowth(false, pts.first().first, null, null, pts)
            return SnapshotGrowth(true, pts.first().first, pts.first().second, pts.last().second, pts)
        }
    }
}

/** A spend in history, for the finders below. [key] is the normalised payee, or "cat:<id>" when there is none. */
data class SpendPoint(val key: String, val name: String, val categoryId: Long?, val date: LocalDate, val amount: Money)

data class RepeatSuggestion(val key: String, val name: String, val categoryId: Long?, val amount: Money, val dayOfMonth: Int, val months: Int)

/** R2-15: payments seen in at least 3 of the last 4 full months with amounts within 10% of each other. */
object RecurringFinder {
    fun find(points: List<SpendPoint>, today: LocalDate, known: Set<String> = emptySet()): List<RepeatSuggestion> {
        val cur = YearMonth.from(today)
        val months = (1..4).map { cur.minusMonths(it.toLong()) }.toSet()
        return points.filter { YearMonth.from(it.date) in months && it.key !in known }
            .groupBy { it.key }
            .mapNotNull { (key, pts) ->
                val byMonth = pts.groupBy { YearMonth.from(it.date) }.mapValues { (_, l) -> l.maxBy { it.amount } }
                if (byMonth.size < 3) return@mapNotNull null
                val amounts = byMonth.values.map { it.amount.paise }.sorted()
                val median = amounts[amounts.size / 2]
                if (median <= 0) return@mapNotNull null
                val near = byMonth.values.filter { abs(it.amount.paise - median) * 10 <= median }
                if (near.size < 3) return@mapNotNull null
                val latest = near.maxBy { it.date }
                val day = near.map { it.date.dayOfMonth }.sorted()[near.size / 2]
                RepeatSuggestion(key, latest.name, latest.categoryId, latest.amount, day, near.size)
            }
            .sortedByDescending { it.amount }
    }
}

/** A repeating item's cost per month (an every-3-months item counts a third). */
data class RepeatCost(val name: String, val categoryId: Long?, val monthly: Money)

data class FixedCosts(val total: Money, val byCategory: Map<Long?, Money>, val fromRepeats: Money, val fromCategories: Money)

object Fixed {
    /**
     * R2-15: repeating items plus the plain average of the last 3 full months of categories marked Fixed that are not
     * already covered by a repeating item.
     */
    fun costs(repeats: List<RepeatCost>, fixedCategoryIds: Set<Long>, spends: List<SpendPoint>, today: LocalDate): FixedCosts {
        val byCat = LinkedHashMap<Long?, Money>()
        repeats.forEach { r -> byCat[r.categoryId] = (byCat[r.categoryId] ?: Money.ZERO) + r.monthly }
        val covered = repeats.mapNotNull { it.categoryId }.toSet()
        val cur = YearMonth.from(today)
        val last3 = (1..3).map { cur.minusMonths(it.toLong()) }.toSet()
        var fromCats = Money.ZERO
        for (c in fixedCategoryIds - covered) {
            val total = spends.filter { it.categoryId == c && YearMonth.from(it.date) in last3 }.map { it.amount }.sum()
            if (total.paise <= 0) continue
            val avg = total.div(3)
            byCat[c] = (byCat[c] ?: Money.ZERO) + avg
            fromCats += avg
        }
        val fromRepeats = repeats.map { it.monthly }.sum()
        return FixedCosts(fromRepeats + fromCats, byCat, fromRepeats, fromCats)
    }
}

data class CategoryTrend(val categoryId: Long, val name: String, val months: List<Pair<YearMonth, Money>>) {
    val latest: Money get() = months.lastOrNull()?.second ?: Money.ZERO
    val previous: Money get() = months.getOrNull(months.size - 2)?.second ?: Money.ZERO
    val change: Money get() = latest - previous
    val changePercent: Int? get() = if (previous.paise <= 0) null else Math.round(change.paise * 100.0 / previous.paise).toInt()
}

data class InsightView(val trends: List<CategoryTrend>, val goingUp: List<CategoryTrend>, val ideas: List<String>)

/** R2-29: per-category spend over the last [n] full months, what is going up, and plain ideas from those numbers. */
object Insights {
    fun of(spends: List<SpendPoint>, names: Map<Long, String>, today: LocalDate, n: Int = 6, fixed: FixedCosts? = null): InsightView {
        val cur = YearMonth.from(today)
        val months = (n downTo 1).map { cur.minusMonths(it.toLong()) }
        val trends = spends.filter { it.categoryId != null && YearMonth.from(it.date) in months }
            .groupBy { it.categoryId!! }
            .map { (id, pts) ->
                val byM = pts.groupBy { YearMonth.from(it.date) }.mapValues { (_, l) -> l.map { it.amount }.sum() }
                CategoryTrend(id, names[id] ?: "Miscellaneous", months.map { it to (byM[it] ?: Money.ZERO) })
            }
            .filter { t -> t.months.any { it.second.paise > 0 } }
            .sortedByDescending { t -> t.months.sumOf { it.second.paise } }
        val goingUp = trends.filter { it.change.paise > 0 && it.previous.paise > 0 && (it.changePercent ?: 0) >= 15 }
            .sortedByDescending { it.change.paise }.take(5)
        val ideas = ArrayList<String>()
        for (t in goingUp.take(3)) {
            val first = t.months.firstOrNull { it.second.paise > 0 } ?: continue
            if (first.first == t.months.last().first) continue
            val firstMonth = first.first.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
            ideas += "${t.name} cost ${Rupees.format(t.latest)} last month, up from ${Rupees.format(first.second)} in $firstMonth."
        }
        val biggest = trends.firstOrNull()
        if (biggest != null) {
            val avg = biggest.months.map { it.second }.sum().div(n)
            ideas += "${biggest.name} is your biggest spend, about ${Rupees.format(avg)} a month on average."
        }
        if (fixed != null && fixed.total.paise > 0) {
            ideas += "Your fixed costs come to ${Rupees.format(fixed.total)} a month. Six months of them is ${Rupees.format(fixed.total * 6)}."
        }
        return InsightView(trends, goingUp, ideas)
    }
}
