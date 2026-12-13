package app.trackit.core.wealth

import java.time.LocalDate

/**
 * Past net worth rebuilt from what is known (R3-42, R4-3). Income is never used to work the past out, because a wrong
 * income figure (own money, a copy of an SMS) would put a made-up amount into "Grew" and "Put in".
 *
 *  - A bank account starts from its nearest known balance (an SMS balance line or a balance set by hand): the last one
 *    at or before the month end, else the first one after it. Only that account's own money in and out between the
 *    balance and the month end is added or taken away, never below zero.
 *  - Cash and card dues are only known now; they are worked back with their own movements since, never below zero.
 *  - An investment is worth its last recorded value at or before the month end. Before its first recorded value it is
 *    taken at that first value, so adding an old investment today does not show up as growth.
 */
object WorthHistory {
    /** A balance seen at [atMillis]. */
    data class Reading(val atMillis: Long, val paise: Long)

    /** A bank account: its known balances and its own movements as (when, change). */
    data class Bank(val readings: List<Reading>, val moves: List<Pair<Long, Long>> = emptyList())

    /** A bank account's balance just before [cutMillis], or null with no balance known at all. */
    fun bankAt(b: Bank, cutMillis: Long): Long? {
        val before = b.readings.filter { it.atMillis < cutMillis }.maxByOrNull { it.atMillis }
        if (before != null) return maxOf(0L, before.paise + b.moves.filter { it.first > before.atMillis && it.first < cutMillis }.sumOf { it.second })
        val after = b.readings.minByOrNull { it.atMillis } ?: return null
        return maxOf(0L, after.paise - b.moves.filter { it.first >= cutMillis && it.first <= after.atMillis }.sumOf { it.second })
    }

    /**
     * Something known only now: [nowPaise] at [asOfMillis], and its movements as (when, change). [owed] is true for a
     * card due, which takes away from net worth.
     */
    data class Worked(val nowPaise: Long, val asOfMillis: Long, val moves: List<Pair<Long, Long>>, val owed: Boolean = false)

    /** An investment's recorded values by date. */
    data class Holding(val values: List<Pair<LocalDate, Long>>)

    /** The value of [w] just before [cutMillis]. */
    fun workedBack(w: Worked, cutMillis: Long): Long {
        var v = w.nowPaise
        for ((at, d) in w.moves) {
            if (at >= cutMillis && at < w.asOfMillis) v -= d
            if (at >= w.asOfMillis && at < cutMillis) v += d
        }
        return maxOf(0L, v)
    }

    /**
     * Net worth at each of [cuts] (month end, and the first moment after it).
     */
    fun points(cuts: List<Pair<LocalDate, Long>>, banks: List<Bank>, worked: List<Worked>, holdings: List<Holding>): List<Pair<LocalDate, Long>> =
        cuts.map { (day, cut) ->
            var total = 0L
            for (b in banks) total += bankAt(b, cut) ?: continue
            for (w in worked) total += if (w.owed) -workedBack(w, cut) else workedBack(w, cut)
            for (h in holdings) {
                val sorted = h.values.sortedBy { it.first }
                val v = sorted.lastOrNull { !it.first.isAfter(day) } ?: sorted.firstOrNull() ?: continue
                total += v.second
            }
            day to total
        }
}
