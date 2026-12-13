package app.trackit.core.period

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.YearMonth

/** A span of days the user picked on Spends, the breakdown, Wealth or the PDF (TX-6, TX-9, WL-9, EX-2). */
sealed interface Period {
    data object ThisMonth : Period
    /** The current month and the [n] − 1 before it. */
    data class LastMonths(val n: Int) : Period
    /** One whole calendar month. */
    data class Month(val month: YearMonth) : Period
    data class Custom(val from: LocalDate, val to: LocalDate) : Period
    /** The calendar month before this one (R3-17). */
    data object LastMonth : Period
    /** 1 January to today. */
    data object ThisYear : Period
    /** From the first record to today (R3-17). [earliest] is set by the app once it knows the first record. */
    data object AllTime : Period

    fun range(today: LocalDate): DateRange = when (this) {
        ThisMonth -> DateRange(today.withDayOfMonth(1), today)
        is LastMonths -> DateRange(today.withDayOfMonth(1).minusMonths((n - 1).toLong()), today)
        is Month -> DateRange(month.atDay(1), month.atEndOfMonth())
        is Custom -> DateRange(from, to)
        LastMonth -> YearMonth.from(today).minusMonths(1).let { DateRange(it.atDay(1), it.atEndOfMonth()) }
        ThisYear -> DateRange(today.withDayOfYear(1), today)
        AllTime -> DateRange(minOf(earliest ?: today.withDayOfMonth(1), today), today)
    }

    fun label(): String = when (this) {
        ThisMonth -> "This month"
        is LastMonths -> if (n == 12) "1 year" else "$n months"
        is Month -> month.month.name.lowercase().replaceFirstChar { it.uppercase() } + " " + month.year
        is Custom -> "Custom"
        LastMonth -> "Last month"
        ThisYear -> "This year"
        AllTime -> "All time"
    }

    /** The words in the period sheet (R3-17). */
    fun sheetLabel(): String = when (this) {
        is LastMonths -> "Last $n months"
        else -> label()
    }

    companion object {
        val choices: List<Period> = listOf(ThisMonth, LastMonths(3), LastMonths(6), LastMonths(12), AllTime)
        /** The list in the period sheet, Custom aside. */
        val sheet: List<Period> = listOf(ThisMonth, LastMonth, LastMonths(3), LastMonths(6), ThisYear, AllTime)
        /** The day of the first record, for [AllTime]. */
        @Volatile var earliest: LocalDate? = null

        /** A custom range, or null when [from] is after [to]. */
        fun custom(from: LocalDate, to: LocalDate): Custom? = if (from.isAfter(to)) null else Custom(from, to)
    }
}

data class DateRange(val from: LocalDate, val to: LocalDate) {
    init { require(!from.isAfter(to)) { "from is after to" } }
    operator fun contains(d: LocalDate) = !d.isBefore(from) && !d.isAfter(to)
    val months: List<YearMonth> get() = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.from(to)) }.toList()

    /** "1 Oct to 11 Dec 2026", "1 to 11 Dec 2026", "11 Dec 2026". */
    fun label(): String {
        fun d(x: LocalDate) = "${x.dayOfMonth} ${x.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }}"
        return when {
            from == to -> "${d(to)} ${to.year}"
            from.year != to.year -> "${d(from)} ${from.year} to ${d(to)} ${to.year}"
            from.month == to.month -> "${from.dayOfMonth} to ${d(to)} ${to.year}"
            else -> "${d(from)} to ${d(to)} ${to.year}"
        }
    }
}

/** One transaction as the breakdown sees it. */
data class BreakItem(
    val date: LocalDate,
    val type: TxnType,
    val amount: Money,
    val categoryId: Long?,
    val tagIds: Set<Long> = emptySet(),
    val accountId: Long? = null,
    val toAccountId: Long? = null,
)

data class BreakRow(val key: Long?, val amount: Money, val count: Int, val share: Double)

data class Breakdown(
    val spent: Money,
    val cameIn: Money,
    val moved: Money,
    val perMonthAverage: Money,
    val byMonth: List<Pair<YearMonth, Money>>,
    val byCategory: List<BreakRow>,
    val byTag: List<BreakRow>,
    val byAccount: List<BreakRow>,
) {
    companion object {
        /**
         * Spending is expenses minus refunds. Transfers and card payments are counted only in [moved],
         * never in spending or income (TX-9, TX-10).
         */
        fun of(items: List<BreakItem>, range: DateRange): Breakdown {
            val inRange = items.filter { it.date in range }
            fun signed(i: BreakItem): Long = when (i.type) {
                TxnType.EXPENSE -> i.amount.paise
                TxnType.REFUND -> -i.amount.paise
                else -> 0
            }
            val spends = inRange.filter { it.type == TxnType.EXPENSE || it.type == TxnType.REFUND }
            val spent = spends.sumOf(::signed)
            val cameIn = inRange.filter { it.type == TxnType.INCOME }.sumOf { it.amount.paise }
            // R5-3: a move seen from both accounts counts once.
            val moved = app.trackit.core.moves.Moves.summarise(inRange.mapIndexedNotNull { n, it ->
                if (it.type.isMove) app.trackit.core.moves.MoveItem(n.toLong(), it.date, it.type, it.amount, it.accountId, it.toAccountId) else null
            }).total.paise
            val months = range.months
            val byMonth = months.map { m -> m to Money(spends.filter { YearMonth.from(it.date) == m }.sumOf(::signed)) }
            fun rows(keys: (BreakItem) -> Collection<Long?>): List<BreakRow> {
                val sums = LinkedHashMap<Long?, Long>(); val counts = HashMap<Long?, Int>()
                for (i in spends) for (k in keys(i)) {
                    sums[k] = (sums[k] ?: 0L) + signed(i)
                    if (i.type == TxnType.EXPENSE) counts[k] = (counts[k] ?: 0) + 1
                }
                val total = sums.values.filter { it > 0 }.sum().toDouble()
                return sums.entries.filter { it.value != 0L }
                    .map { BreakRow(it.key, Money(it.value), counts[it.key] ?: 0, if (total > 0) it.value.coerceAtLeast(0) / total else 0.0) }
                    .sortedWith(compareByDescending<BreakRow> { it.amount.paise }.thenBy { it.key ?: Long.MAX_VALUE })
            }
            return Breakdown(
                spent = Money(spent), cameIn = Money(cameIn), moved = Money(moved),
                perMonthAverage = Money(if (months.isEmpty()) 0 else spent / months.size),
                byMonth = byMonth,
                byCategory = rows { listOf(it.categoryId) },
                byTag = rows { it.tagIds.toList() },
                byAccount = rows { listOf(it.accountId) },
            )
        }
    }
}
