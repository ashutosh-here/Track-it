package app.trackit.core.ledger

import app.trackit.core.model.Money
import app.trackit.core.wealth.WorthLine
import java.time.LocalDate
import java.time.YearMonth

/**
 * The Wealth chart and its three figures from the one ledger (R11-10, R11-11). Every point is the same net worth the
 * total shows, so the line ends exactly where the total is: entering a balance or a holding today is no jump.
 * Grew is the change in net worth over the period, Put in the money actually paid into investments in it (from a bank
 * or cut from salary), and Market what investments gained or lost on their own (R11-11). A starting value is neither.
 */
object LedgerChart {
    /** Days to draw: every day for a short period, else every month end. [dayEnd] gives the last moment of a day. */
    fun days(from: LocalDate, today: LocalDate): List<LocalDate> {
        if (!from.isBefore(today)) return emptyList()
        val out = ArrayList<LocalDate>()
        if (from.plusDays(120).isAfter(today)) {
            var d = from.plusDays(1)
            while (d.isBefore(today)) { out += d; d = d.plusDays(1) }
        } else {
            var m = YearMonth.from(from)
            while (true) {
                val end = m.atEndOfMonth()
                if (!end.isBefore(today)) break
                if (end.isAfter(from)) out += end
                m = m.plusMonths(1)
            }
        }
        return out
    }

    /**
     * [from] is the day before the period starts and [fromMs] the last moment of it; [cuts] are the days inside with
     * their last moment; [nowMs] is now.
     */
    fun line(ledger: Ledger, from: LocalDate, fromMs: Long, cuts: List<Pair<LocalDate, Long>>, today: LocalDate, nowMs: Long): WorthLine {
        val pts = ArrayList<Pair<LocalDate, Long>>()
        pts += from to fromMs
        for ((d, ms) in cuts) if (d.isAfter(from) && d.isBefore(today) && ms in (fromMs + 1) until nowMs) pts += d to ms
        pts += today to nowMs
        val market = ledger.lines(fromMs, nowMs).filter { it.why == Why.MARKET }.sortedBy { it.atMillis }
        fun marketTo(ms: Long) = market.asSequence().takeWhile { it.atMillis <= ms }.sumOf { it.paise }
        val worth = pts.map { (d, ms) -> d to Money(ledger.netWorth(ms)) }
        val base = pts.map { (d, ms) -> d to Money(ledger.netWorth(ms) - marketTo(ms)) }
        val sums = LedgerSums.of(ledger, fromMs, nowMs)
        return WorthLine(worth, base, Money(sums.end - sums.start), Money(sums.putIn), Money(sums.market), from)
    }
}
