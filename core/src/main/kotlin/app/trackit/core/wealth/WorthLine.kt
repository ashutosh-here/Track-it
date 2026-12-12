package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.time.LocalDate

/**
 * The Wealth chart (R3-31): net worth over the period from the saved monthly history, and the same line without
 * market gains (the dashed "Put in"). Grew is the change in net worth; Market is what investments gained beyond
 * the money put into them; Put in is the rest, the money you added from your own income.
 */
data class WorthLine(
    val worth: List<Pair<LocalDate, Money>>,
    val base: List<Pair<LocalDate, Money>>,
    val grew: Money,
    val putIn: Money,
    val market: Money,
    val from: LocalDate?,
) {
    companion object {
        /**
         * [snapshots] are the saved net worth points, [now] today's figure. [holdWorth] and [holdPutIn] are the
         * investments' value and the value without market gains, over the same window. [from] null means all time.
         */
        fun of(
            snapshots: List<Pair<LocalDate, Money>>,
            now: Money,
            today: LocalDate,
            from: LocalDate?,
            holdWorth: List<Pair<LocalDate, Money>>,
            holdPutIn: List<Pair<LocalDate, Money>>,
        ): WorthLine {
            val sorted = snapshots.filter { !it.first.isAfter(today) }.sortedBy { it.first }
            // The point at the start of the window is the last one on or before it, so the line starts where the window starts.
            val before = from?.let { f -> sorted.lastOrNull { !it.first.isAfter(f) } }
            val inside = sorted.filter { (d, _) -> (from == null || d.isAfter(from)) && d.isBefore(today) }
            val pts = buildList {
                if (before != null) add(from!! to before.second)
                addAll(inside)
                add(today to now)
            }
            val start = pts.first().second
            fun marketAt(d: LocalDate): Money {
                val w = holdWorth.lastOrNull { !it.first.isAfter(d) }?.second ?: return Money.ZERO
                val p = holdPutIn.lastOrNull { !it.first.isAfter(d) }?.second ?: return Money.ZERO
                return w - p
            }
            val m0 = marketAt(pts.first().first)
            val base = pts.map { (d, w) -> d to (w - (marketAt(d) - m0)) }
            val grew = now - start
            val market = marketAt(today) - m0
            return WorthLine(if (pts.size >= 2) pts else emptyList(), if (pts.size >= 2) base else emptyList(), grew, grew - market, market, pts.first().first.takeIf { pts.size >= 2 })
        }
    }
}
