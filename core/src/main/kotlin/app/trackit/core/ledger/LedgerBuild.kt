package app.trackit.core.ledger

import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType

/**
 * Turns the app's accounts, transactions, bank messages and holdings into [Book]s for the [Ledger] (R11-3, R11-7,
 * R11-8, R11-11, R11-12). Plain data in, so the whole of it is tested away from the phone.
 */
object LedgerBuild {
    /** An account. [counts] is false for one that is archived or kept out of net worth. */
    data class Acct(
        val id: Long,
        val name: String,
        val kind: AccountKind,
        val balancePaise: Long?,
        val balanceAt: Long?,
        val hand: Boolean,
        val counts: Boolean = true,
        val cash: Boolean = false,
        /**
         * For a credit card with no due typed by hand: card spends and bill payments before this moment are taken
         * as settled, so dues are counted from here (R11-12a). Null counts the card from its first spend.
         */
        val settledBefore: Long? = null,
    )

    data class Txn(
        val id: Long,
        val type: TxnType,
        val paise: Long,
        val atMillis: Long,
        val accountId: Long?,
        val toAccountId: Long?,
        val label: String,
        val salary: Boolean = false,
    )

    /**
     * A bank message. [accountId] is the account it is about. [stale] is a re-sent copy or a message about an older
     * day: its balance is not a current balance, and the money it tells of moved on the day it states.
     */
    data class Msg(val txnId: Long?, val receivedAt: Long, val debit: Boolean, val accountId: Long?, val balancePaise: Long?, val stale: Boolean = false)

    /** A holding's value at [atMillis]; [added] is money put in at that moment. */
    data class Point(val atMillis: Long, val value: Long, val added: Long = 0)

    /**
     * A holding. [closedAt] is when it matured and was paid out into a bank. [createdAt] is the moment of the point
     * written when the holding was entered: its value is what the owner said it was worth then, so it is where the
     * holding's book is anchored, and points dated before it (values recorded for older days, or instalments that
     * fell due before it was entered) explain the history behind that value.
     */
    data class Holding(val id: Long, val name: String, val points: List<Point>, val closedAt: Long? = null, val createdAt: Long? = null)

    private fun bankLike(k: AccountKind) = k == AccountKind.BANK || k == AccountKind.DEBIT_CARD || k == AccountKind.WALLET || k == AccountKind.UPI

    /**
     * R14-1: a card's known points. It starts from the due typed by hand, or else owes nothing at [settledBefore]
     * (older spends taken as paid, R11-12a) or before its first entry. From there, whenever bill payments and refunds
     * come to more than the spends recorded, the card is put back to owing nothing: a card never owes you money here,
     * so a bill counted twice, or one paying for spends the app never saw, can't make net worth look higher.
     */
    fun cardAnchors(given: List<Anchor>, entries: List<Entry>, settledBefore: Long?): List<Anchor> {
        val out = ArrayList<Anchor>()
        val start = given.minByOrNull { it.atMillis }
            ?: Anchor(settledBefore ?: ((entries.minOfOrNull { it.atMillis } ?: 0L) - 1), 0, AnchorKind.ASSUMED)
        out += start
        var run = start.paise
        val after = entries.filter { it.atMillis > start.atMillis }.groupBy { it.atMillis }.toSortedMap()
        val hands = given.filter { it !== start }.sortedBy { it.atMillis }
        var h = 0
        for ((t, group) in after) {
            // A later due typed by hand stands, with what came after it on top.
            while (h < hands.size && hands[h].atMillis < t) { out += hands[h]; run = hands[h].paise; h++ }
            run += group.sumOf { it.paise }
            if (h < hands.size && hands[h].atMillis == t) { out += hands[h]; run = hands[h].paise; h++ }
            if (run > 0) { out += Anchor(t, 0, AnchorKind.CARD_PAID); run = 0 }
        }
        while (h < hands.size) out += hands[h++]
        return out
    }

    fun accountKey(id: Long) = "a:$id"
    fun holdingKey(id: Long) = "h:$id"

    /**
     * [salaryAccount] is the bank the salary comes into: income and spends saved without an account are taken as
     * going into and out of it (R11-7a).
     */
    fun books(accounts: List<Acct>, txns: List<Txn>, msgs: List<Msg>, holdings: List<Holding>, salaryAccount: Long?): List<Book> {
        val byTxn = msgs.filter { it.txnId != null }.groupBy { it.txnId!! }
        val salary = salaryAccount?.takeIf { s -> accounts.any { it.id == s && it.counts && bankLike(it.kind) } }
        val readings = msgs.filter { it.accountId != null && it.balancePaise != null && !it.stale }.groupBy { it.accountId!! }

        // Which accounts are counted, and their known balances.
        val anchors = HashMap<Long, List<Anchor>>()
        val kinds = HashMap<Long, Acct>()
        for (a in accounts) {
            if (!a.counts) continue
            val list = ArrayList<Anchor>()
            when {
                a.cash -> if (a.balanceAt != null) list += Anchor(a.balanceAt, a.balancePaise ?: 0, AnchorKind.HAND)
                a.kind == AccountKind.CREDIT_CARD -> if (a.hand && a.balanceAt != null && a.balancePaise != null) list += Anchor(a.balanceAt, -a.balancePaise, AnchorKind.HAND)
                bankLike(a.kind) || a.kind == AccountKind.CASH -> {
                    for (r in readings[a.id].orEmpty()) list += Anchor(r.receivedAt, r.balancePaise!!, AnchorKind.BANK)
                    if (a.balanceAt != null && a.balancePaise != null) {
                        val own = Anchor(a.balanceAt, a.balancePaise, if (a.hand) AnchorKind.HAND else AnchorKind.BANK)
                        if (list.none { it.atMillis == own.atMillis && it.paise == own.paise }) list += own
                    }
                }
            }
            val counted = when {
                a.cash -> a.balanceAt != null
                a.kind == AccountKind.CREDIT_CARD -> true
                else -> list.isNotEmpty() || a.id == salary
            }
            if (!counted) continue
            anchors[a.id] = list.distinct()
            kinds[a.id] = a
        }

        // When each side of a transaction reached its account: the time of its own bank message, so a balance in that
        // message already holds it (R11-3c). Without a message, or with a stale one, the transaction's own time.
        fun eff(t: Txn, debit: Boolean?): Long {
            val m = byTxn[t.id].orEmpty().filter { !it.stale && (debit == null || it.debit == debit) }.minByOrNull { it.receivedAt }
            return m?.receivedAt ?: t.atMillis
        }

        val entries = HashMap<Long, ArrayList<Entry>>()
        fun add(acct: Long?, e: Entry) { if (acct != null && acct in kinds) entries.getOrPut(acct) { ArrayList() } += e }
        for (t in txns) {
            when {
                t.type.isMove -> {
                    if (t.accountId != null && t.accountId == t.toAccountId) continue
                    val bill = t.type == TxnType.CARD_PAYMENT || kinds[t.toAccountId]?.kind == AccountKind.CREDIT_CARD
                    add(t.accountId, Entry(eff(t, true), -t.paise, if (bill) Why.CARD_BILL else Why.MOVE_OUT, t.label, t.id))
                    add(t.toAccountId, Entry(eff(t, false), t.paise, if (bill) Why.CARD_BILL else Why.MOVE_IN, t.label, t.id))
                }
                t.type == TxnType.EXPENSE -> {
                    val acct = t.accountId ?: salary
                    val card = kinds[acct]?.kind == AccountKind.CREDIT_CARD
                    add(acct, Entry(eff(t, null), -t.paise, if (card) Why.CARD_SPEND else Why.SPEND, t.label, t.id))
                }
                t.type == TxnType.INCOME -> add(t.accountId ?: salary, Entry(eff(t, null), t.paise, if (t.salary) Why.SALARY else Why.INCOME, t.label, t.id))
                t.type == TxnType.REFUND -> add(t.accountId ?: salary, Entry(eff(t, null), t.paise, Why.REFUND, t.label, t.id))
            }
        }

        val books = ArrayList<Book>()
        for ((id, a) in kinds) {
            val own = entries[id].orEmpty()
            var list = anchors[id].orEmpty()
            if (a.kind == AccountKind.CREDIT_CARD) list = cardAnchors(list, own, a.settledBefore)
            books += Book(accountKey(id), a.name, list, own, accountId = id, owed = a.kind == AccountKind.CREDIT_CARD, flatBefore = true)
        }
        for (h in holdings) {
            val pts = h.points.sortedBy { it.atMillis }
            if (pts.isEmpty()) continue
            // R11-11b: the value given when the holding was entered is money already owned, so it is neither put in
            // nor growth. It anchors the book; everything else is an entry before or after it.
            val c = h.createdAt?.let { at -> pts.indexOfFirst { it.atMillis == at } }?.takeIf { it >= 0 } ?: 0
            val list = ArrayList<Entry>()
            // Instalments that fell due before the holding was entered are inside the value given then.
            val builtBefore = (0 until c).any { pts[it].added != 0L }
            for (i in pts.indices) {
                val p = pts[i]
                val change = if (i == 0) 0L else p.value - pts[i - 1].value
                if (i == c) {
                    // The point the holding was entered with: older recorded values lead up to it as market moves;
                    // a value built from instalments alone is taken as already counted in it.
                    if (i > 0 && !builtBefore && change != 0L) list += Entry(p.atMillis, change, Why.MARKET, h.name)
                    continue
                }
                if (h.closedAt != null && p.atMillis == h.closedAt && p.value == 0L && i > 0) {
                    list += Entry(p.atMillis, change, Why.MOVE_OUT, "${h.name} matured")
                    continue
                }
                if (p.added != 0L) list += Entry(p.atMillis, p.added, Why.PUT_IN, h.name)
                if (i > 0 && change - p.added != 0L) list += Entry(p.atMillis, change - p.added, Why.MARKET, h.name)
            }
            val a = pts[c]
            val anchorAt = if (c == 0) Long.MIN_VALUE / 4 else a.atMillis
            books += Book(holdingKey(h.id), h.name, listOf(Anchor(anchorAt, a.value, AnchorKind.HAND)), list, holdingId = h.id)
        }
        return books.sortedBy { it.key }
    }
}
