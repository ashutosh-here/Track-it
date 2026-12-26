package app.trackit.core.ledger

/**
 * R11-8: one place that works out every account's balance, net worth at any moment, and the ledger of what changed
 * them. Balances, the net worth chart, Grew, Put in and Market all come from here, so they can never disagree.
 *
 * Each account or holding is a [Book]: known balances ([Anchor]) and entries (money in and out). Its value at a moment
 * is the last known balance at or before it plus the entries after that balance. A balance includes every entry at or
 * before its own moment. Before the first known balance, the value is that balance less the entries in between.
 *
 * The ledger for a period is every entry inside it, plus one line wherever a known balance differs from what the
 * entries before it add up to (a bank balance that disagrees, or a balance typed by hand). By construction the lines
 * add up to the change in net worth over the period, to the paisa.
 */
enum class Why {
    SALARY, INCOME, SPEND, REFUND, MOVE_IN, MOVE_OUT, CARD_SPEND, CARD_BILL, PUT_IN, MARKET,
    /** A balance typed by hand differs from the entries before it. */
    BALANCE_HAND,
    /** A bank message's balance differs from the entries before it. */
    BALANCE_BANK,
    /** A starting point the app assumed (older card spends taken as paid). */
    ASSUMED,
}

/**
 * [CARD_PAID] (R14-1): a card's bill payments came to more than the spends recorded on it, so it would show as owing
 * you money. A card is never in credit here: the extra is taken as paying spends the app never saw.
 */
enum class AnchorKind { HAND, BANK, ASSUMED, CARD_PAID }

data class Anchor(val atMillis: Long, val paise: Long, val kind: AnchorKind)

data class Entry(val atMillis: Long, val paise: Long, val why: Why, val label: String, val txnId: Long? = null)

/** A value in net worth: worth is signed, so a card's dues are a negative value. */
data class Book(
    val key: String,
    val name: String,
    val anchors: List<Anchor>,
    val entries: List<Entry>,
    val accountId: Long? = null,
    val holdingId: Long? = null,
    val owed: Boolean = false,
    /**
     * R14-2: the book is known only from its first balance. Before it the value stays at that balance, and entries
     * before it change nothing: without a balance to start from, working back from a later one guesses, and with
     * outflows the app never saw (investments, money sent to people) it can go far below zero.
     */
    val flatBefore: Boolean = false,
)

data class Line(
    val atMillis: Long,
    val paise: Long,
    val why: Why,
    val label: String,
    val book: String,
    val bookName: String,
    val accountId: Long? = null,
    val holdingId: Long? = null,
    val txnId: Long? = null,
)

class Ledger(books: List<Book>) {
    private class Prepared(val book: Book) {
        val anchors = book.anchors.withIndex().sortedWith(compareBy({ it.value.atMillis }, { it.index })).map { it.value }
        val entries = book.entries.sortedBy { it.atMillis }
        private val times = LongArray(entries.size) { entries[it].atMillis }
        private val prefix = LongArray(entries.size + 1).also { p -> for (i in entries.indices) p[i + 1] = p[i] + entries[i].paise }

        /** Number of entries at or before [t]. */
        private fun upto(t: Long): Int {
            var lo = 0
            var hi = times.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (times[m] <= t) lo = m + 1 else hi = m }
            return lo
        }

        /** Sum of entries in (a, b]. */
        fun sumIn(a: Long, b: Long): Long = if (b <= a) 0L else prefix[upto(b)] - prefix[upto(a)]

        fun value(t: Long): Long {
            if (anchors.isEmpty()) return prefix[upto(t)]
            var k = -1
            var lo = 0
            var hi = anchors.size
            while (lo < hi) { val m = (lo + hi) ushr 1; if (anchors[m].atMillis <= t) { k = m; lo = m + 1 } else hi = m }
            if (k >= 0) return anchors[k].paise + sumIn(anchors[k].atMillis, t)
            val first = anchors[0]
            if (book.flatBefore) return first.paise
            return first.paise - sumIn(t, first.atMillis)
        }

        /** R14-2: entries at or before this moment are left out of the book's changes. */
        val ignoredUpTo: Long? = if (book.flatBefore && anchors.isNotEmpty()) anchors[0].atMillis else null

        /** R14-2: true when the book has activity before its first balance, which it cannot account for. */
        val unexplainedBefore: Boolean = ignoredUpTo != null && entries.any { it.atMillis < ignoredUpTo }

        /** How much the known balance at [k] differs from the one before it plus the entries in between. */
        fun correction(k: Int): Long =
            anchors[k].paise - (anchors[k - 1].paise + sumIn(anchors[k - 1].atMillis, anchors[k].atMillis))
    }

    private val books = books.map { Prepared(it) }

    val keys: List<String> get() = books.map { it.book.key }

    fun book(key: String): Book? = books.firstOrNull { it.book.key == key }?.book

    /** The value of one book at [atMillis]: everything at or before that moment counts. */
    fun value(key: String, atMillis: Long): Long = books.firstOrNull { it.book.key == key }?.value(atMillis) ?: 0L

    fun netWorth(atMillis: Long): Long = books.sumOf { it.value(atMillis) }

    /** Every change in (fromMillis, toMillis], oldest first. */
    fun lines(fromMillis: Long, toMillis: Long): List<Line> {
        val out = ArrayList<Line>()
        for (p in books) {
            val b = p.book
            val skip = p.ignoredUpTo
            for (e in p.entries) if (e.atMillis > fromMillis && e.atMillis <= toMillis && e.paise != 0L && (skip == null || e.atMillis > skip)) {
                out += Line(e.atMillis, e.paise, e.why, e.label, b.key, b.name, b.accountId, b.holdingId, e.txnId)
            }
            for (k in 1 until p.anchors.size) {
                val a = p.anchors[k]
                if (a.atMillis <= fromMillis || a.atMillis > toMillis) continue
                val c = p.correction(k)
                if (c == 0L) continue
                val why = when (a.kind) { AnchorKind.HAND -> Why.BALANCE_HAND; AnchorKind.BANK -> Why.BALANCE_BANK; AnchorKind.ASSUMED, AnchorKind.CARD_PAID -> Why.ASSUMED }
                val label = when (a.kind) {
                    AnchorKind.HAND -> "Balance you set"
                    AnchorKind.BANK -> "Balance in a bank message"
                    AnchorKind.ASSUMED -> "Older card spends taken as paid"
                    AnchorKind.CARD_PAID -> "Bill paid was more than the spends recorded"
                }
                out += Line(a.atMillis, c, why, label, b.key, b.name, b.accountId, b.holdingId)
            }
        }
        return out.sortedWith(compareBy({ it.atMillis }, { it.book }))
    }

    /**
     * R14-2: the first moment from which every account's changes are accounted for: the latest first balance among
     * accounts that had activity before it. Null when no account had any. Before it, net worth can't be told.
     */
    fun knownFrom(): Long? = books.filter { it.unexplainedBefore && !it.book.owed }.maxOfOrNull { it.ignoredUpTo!! }

    companion object {
        /** Net worth at each moment in [cuts]. */
        fun points(ledger: Ledger, cuts: List<Long>): List<Long> = cuts.map { ledger.netWorth(it) }
    }
}

/** What a period of the ledger adds up to (R11-11). */
data class LedgerSums(val start: Long, val end: Long, val lines: Long, val putIn: Long, val market: Long) {
    /** Grew is the change in net worth, and always equals the lines (R11-11c). */
    val grew: Long get() = end - start

    companion object {
        fun of(ledger: Ledger, fromMillis: Long, toMillis: Long): LedgerSums {
            val l = ledger.lines(fromMillis, toMillis)
            return LedgerSums(
                ledger.netWorth(fromMillis), ledger.netWorth(toMillis), l.sumOf { it.paise },
                l.filter { it.why == Why.PUT_IN }.sumOf { it.paise },
                l.filter { it.why == Why.MARKET }.sumOf { it.paise },
            )
        }
    }
}
