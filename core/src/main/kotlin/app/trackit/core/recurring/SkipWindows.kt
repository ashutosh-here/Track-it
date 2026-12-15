package app.trackit.core.recurring

import java.time.LocalDate

/** R11-9: dates when a repeating item or a goal's set-aside is skipped, start and end included. */
data class SkipWindow(val start: LocalDate, val end: LocalDate) {
    operator fun contains(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
}

object SkipWindows {
    /** "2027-01-01..2027-06-30;2027-09-01..2027-09-30". */
    fun parse(s: String?): List<SkipWindow> = s.orEmpty().split(';').mapNotNull { part ->
        val (a, b) = part.split("..").takeIf { it.size == 2 } ?: return@mapNotNull null
        val start = runCatching { LocalDate.parse(a.trim()) }.getOrNull() ?: return@mapNotNull null
        val end = runCatching { LocalDate.parse(b.trim()) }.getOrNull() ?: return@mapNotNull null
        if (end.isBefore(start)) SkipWindow(end, start) else SkipWindow(start, end)
    }.sortedBy { it.start }

    fun format(l: List<SkipWindow>): String = l.sortedBy { it.start }.joinToString(";") { "${it.start}..${it.end}" }

    fun skipped(l: List<SkipWindow>, d: LocalDate): Boolean = l.any { d in it }

    /** [dates] without the skipped ones. */
    fun without(l: List<SkipWindow>, dates: List<LocalDate>): List<LocalDate> = if (l.isEmpty()) dates else dates.filter { !skipped(l, it) }

    /** The settings key for a repeating item's or a goal's skip dates. */
    fun keyFor(recurringId: Long) = "skip.r.$recurringId"
    fun keyForGoal(goalId: Long) = "skip.g.$goalId"
}
