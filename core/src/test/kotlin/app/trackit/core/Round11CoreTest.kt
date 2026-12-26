package app.trackit.core

import app.trackit.core.ledger.AnchorKind
import app.trackit.core.ledger.Ledger
import app.trackit.core.ledger.LedgerBuild
import app.trackit.core.ledger.LedgerChart
import app.trackit.core.ledger.LedgerBuild.Acct
import app.trackit.core.ledger.LedgerBuild.Holding
import app.trackit.core.ledger.LedgerBuild.Msg
import app.trackit.core.ledger.LedgerBuild.Point
import app.trackit.core.ledger.LedgerBuild.Txn
import app.trackit.core.ledger.LedgerSums
import app.trackit.core.ledger.Why
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import app.trackit.core.recurring.DayRule
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import app.trackit.core.recurring.SkipWindow
import app.trackit.core.recurring.SkipWindows
import app.trackit.core.wealth.Liquidity
import app.trackit.core.wealth.TypeColours
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.random.Random

/**
 * Round 11: the ledger and balances. Every amount here is a sample, not the owner's data. The randomised test plays a
 * made-up bank history against the ledger and checks it to the paisa.
 */
class Round11CoreTest {
    private fun r(rupees: Long) = rupees * 100
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val t0 = 1_785_000_000_000L

    private val bank = Acct(1, "Sample Bank 1111", AccountKind.BANK, null, null, hand = false)
    private val bank2 = Acct(2, "Other Bank 2222", AccountKind.BANK, null, null, hand = false)
    private val card = Acct(4, "Sample Card 4444", AccountKind.CREDIT_CARD, null, null, hand = false)

    // ---------- R11-3: balances ----------

    @Test fun `R11-3c money already inside a bank message's balance is not added again when the other side arrives later`() {
        // A sample: 52,300 comes in; the bank's message at 10:00 already says 1,50,000.50. The app saves the
        // transaction at 10:20, when the second message of the move arrives. The old sum gave 2,02,300.50.
        val atMsg = t0 + 10 * hour
        val txn = Txn(7, TxnType.TRANSFER, r(52_300), atMsg + 20 * min, accountId = 2, toAccountId = 1, label = "Own transfer")
        val msgs = listOf(
            Msg(7, atMsg, debit = false, accountId = 1, balancePaise = 1_50_000_50),
            Msg(7, atMsg + 20 * min, debit = true, accountId = 2, balancePaise = r(10_000)),
        )
        val l = Ledger(LedgerBuild.books(listOf(bank, bank2), listOf(txn), msgs, emptyList(), null))
        assertEquals(1_50_000_50, l.value("a:1", atMsg + day))
        assertEquals(r(10_000), l.value("a:2", atMsg + day))
        // The old way: last balance plus everything dated after it.
        val old = 1_50_000_50 + r(52_300)
        assertEquals(2_02_300_50, old)
        // Nothing is left over as a correction either.
        assertTrue(l.lines(t0, atMsg + day).none { it.why == Why.BALANCE_BANK })
    }

    @Test fun `R11-3c a salary posted at 9 and its bank message at 8 are counted once`() {
        val sms = t0 + 8 * hour
        val txn = Txn(1, TxnType.INCOME, r(48_000), t0 + 9 * hour, accountId = 1, toAccountId = null, label = "Salary", salary = true)
        val l = Ledger(LedgerBuild.books(listOf(bank), listOf(txn), listOf(Msg(1, sms, false, 1, r(98_000))), emptyList(), 1))
        assertEquals(r(98_000), l.value("a:1", t0 + day))
        // R14-2: before its first balance the account stays at it, and the salary inside that balance adds nothing.
        assertEquals(r(98_000), l.value("a:1", sms - 1))
        assertEquals(0L, LedgerSums.of(l, t0, t0 + day).grew)
    }

    @Test fun `R11-3b a balance typed by hand is what shows from then on, with later money in and out on top`() {
        val typed = t0 + 2 * day
        val a = bank.copy(balancePaise = r(1_20_000), balanceAt = typed, hand = true)
        val txns = listOf(
            Txn(1, TxnType.EXPENSE, r(500), t0 + day, 1, null, "Before"),
            Txn(2, TxnType.EXPENSE, r(700), typed + hour, 1, null, "After"),
            Txn(3, TxnType.INCOME, r(2_000), typed + 2 * hour, 1, null, "After in"),
        )
        val msgs = listOf(Msg(1, t0 + day, true, 1, r(90_000)))
        val l = Ledger(LedgerBuild.books(listOf(a), txns, msgs, emptyList(), null))
        assertEquals(r(1_20_000), l.value("a:1", typed))
        assertEquals(r(1_20_000) - r(700) + r(2_000), l.value("a:1", typed + day))
        // The difference from the bank's older balance is one line, marked as set by you.
        val set = l.lines(t0, typed + day).single { it.why == Why.BALANCE_HAND }
        assertEquals(r(1_20_000) - r(90_000), set.paise)
    }

    @Test fun `R11-3a the balance shown and the balance to edit are the same number`() {
        // The list and the edit sheet both read the ledger's value now; the stored last balance is only its start.
        val a = bank.copy(balancePaise = r(40_000), balanceAt = t0, hand = false)
        val txns = listOf(Txn(1, TxnType.EXPENSE, r(1_000), t0 + hour, 1, null, "Shop"))
        val l = Ledger(LedgerBuild.books(listOf(a), txns, emptyList(), emptyList(), null))
        val shown = l.value("a:1", t0 + day)
        assertEquals(r(39_000), shown)
        // Saving that same number by hand changes nothing.
        val saved = Ledger(LedgerBuild.books(listOf(a.copy(balancePaise = shown, balanceAt = t0 + day, hand = true)), txns, emptyList(), emptyList(), null))
        assertEquals(shown, saved.value("a:1", t0 + 2 * day))
        assertTrue(saved.lines(t0, t0 + 2 * day).none { it.why == Why.BALANCE_HAND })
    }

    @Test fun `R11-3d a re-sent old bank alert does not change the balance`() {
        val msgs = listOf(
            Msg(1, t0 + hour, true, 1, r(60_000)),
            // The same alert again a week later, with the old balance.
            Msg(null, t0 + 7 * day, true, 1, r(61_000), stale = true),
        )
        val txns = listOf(Txn(1, TxnType.EXPENSE, r(1_000), t0 + hour, 1, null, "Shop"))
        val l = Ledger(LedgerBuild.books(listOf(bank), txns, msgs, emptyList(), null))
        assertEquals(r(60_000), l.value("a:1", t0 + 8 * day))
    }

    @Test fun `R11-3e a message about an older day does not replace a newer balance`() {
        val msgs = listOf(
            Msg(1, t0 + 5 * day, true, 1, r(80_000)),
            // Tells of a spend on day 1, arrives on day 6, with the balance of day 1.
            Msg(2, t0 + 6 * day, true, 1, r(99_000), stale = true),
        )
        val txns = listOf(
            Txn(2, TxnType.EXPENSE, r(1_000), t0 + day, 1, null, "Old spend"),
            Txn(1, TxnType.EXPENSE, r(2_000), t0 + 5 * day, 1, null, "Shop"),
        )
        val l = Ledger(LedgerBuild.books(listOf(bank), txns, msgs, emptyList(), null))
        assertEquals(r(80_000), l.value("a:1", t0 + 7 * day))
        // R14-2: day 0 is before the first balance (day 5), so it shows that balance, not one worked back from it.
        assertEquals(r(80_000), l.value("a:1", t0))
    }

    // ---------- R11-7: salary account ----------

    @Test fun `R11-7a a spend with no account comes out of the salary account`() {
        val a = bank.copy(balancePaise = r(50_000), balanceAt = t0, hand = true)
        val txns = listOf(Txn(1, TxnType.EXPENSE, r(1_200), t0 + hour, null, null, "Groceries"))
        val withSalary = Ledger(LedgerBuild.books(listOf(a), txns, emptyList(), emptyList(), salaryAccount = 1))
        assertEquals(r(48_800), withSalary.value("a:1", t0 + day))
        val line = withSalary.lines(t0, t0 + day).single()
        assertEquals(Why.SPEND, line.why)
        assertEquals(1L, line.accountId)
    }

    @Test fun `R11-7b an overspend month lowers the salary account and net worth by exactly what was spent`() {
        val start = t0
        val a = bank.copy(balancePaise = r(30_000), balanceAt = start, hand = true)
        val salary = Txn(1, TxnType.INCOME, r(60_000), start + day, 1, null, "Salary", salary = true)
        val sip = Txn(2, TxnType.TRANSFER, r(10_000), start + 2 * day, 1, null, "Sample SIP")
        // Planned 35,000 of spends; 45,000 went.
        val spends = (0 until 9).map { Txn(10L + it, TxnType.EXPENSE, r(5_000), start + (3 + it) * day, if (it % 2 == 0) null else 1, null, "Spend $it") }
        val h = Holding(1, "Sample fund", listOf(Point(start, r(1_00_000)), Point(start + 2 * day, r(1_10_000), r(10_000))))
        val l = Ledger(LedgerBuild.books(listOf(a), listOf(salary, sip) + spends, emptyList(), listOf(h), 1))
        val end = start + 30 * day
        assertEquals(r(30_000) + r(60_000) - r(10_000) - r(45_000), l.value("a:1", end))
        assertEquals(r(35_000), l.value("a:1", end))
        val sums = LedgerSums.of(l, start, end)
        // Salary in, spends out; the SIP only moved money.
        assertEquals(r(60_000) - r(45_000), sums.grew)
        assertEquals(sums.grew, sums.lines)
        // Against a 35,000 month the extra 10,000 is 10,000 less in the bank and in net worth.
        val planned = Ledger(LedgerBuild.books(listOf(a), listOf(salary, sip) + spends.take(7), emptyList(), listOf(h), 1))
        assertEquals(r(10_000), planned.value("a:1", end) - l.value("a:1", end))
        assertEquals(r(10_000), planned.netWorth(end) - l.netWorth(end))
    }

    // ---------- R11-8: ledger ----------

    @Test fun `R11-8b the lines add up to the change in net worth over the period`() {
        val a = bank.copy(balancePaise = r(20_000), balanceAt = t0, hand = true)
        val txns = listOf(
            Txn(1, TxnType.INCOME, r(5_000), t0 + day, 1, null, "In"),
            Txn(2, TxnType.EXPENSE, r(1_250), t0 + 2 * day, 4, null, "Card spend"),
            Txn(3, TxnType.CARD_PAYMENT, r(1_250), t0 + 3 * day, 1, 4, "Card bill"),
        )
        val msgs = listOf(Msg(1, t0 + day, false, 1, r(25_100)))
        val l = Ledger(LedgerBuild.books(listOf(a, card), txns, msgs, emptyList(), null))
        for ((f, t) in listOf(t0 - day to t0 + 10 * day, t0 + hour to t0 + 2 * day + hour, t0 + 2 * day to t0 + 3 * day)) {
            assertEquals(l.netWorth(t) - l.netWorth(f), l.lines(f, t).sumOf { it.paise })
        }
        // The bank's message said 100 more than the entries: that shows as its own line, so it still adds up.
        assertEquals(r(100), l.lines(t0, t0 + 10 * day).single { it.why == Why.BALANCE_BANK }.paise)
    }

    @Test fun `R11-8c randomised check to the paisa, accounts against their lines and net worth against all lines`() {
        repeat(300) { seed -> randomRun(seed) }
    }

    private class Truth {
        val changes = ArrayList<Triple<Long, String, Long>>()
        val sets = ArrayList<Triple<Long, String, Long>>()
        val start = HashMap<String, Long>()
        /** R14-1: moments where the card went into credit and is put back to owing nothing. */
        val clamps = ArrayList<Triple<Long, String, Long>>()
        fun at(key: String, t: Long): Long {
            val evs = (changes.filter { it.second == key }.map { Triple(it.first, 0, it.third) } + sets.filter { it.second == key }.map { Triple(it.first, 1, it.third) } +
                clamps.filter { it.second == key }.map { Triple(it.first, 2, it.third) })
                .filter { it.first <= t }.sortedWith(compareBy({ it.first }, { it.second }))
            var v = start[key] ?: 0L
            for (e in evs) v = if (e.second == 0) v + e.third else e.third
            return v
        }
    }

    private fun randomRun(seed: Int) {
        val rnd = Random(seed)
        val truth = Truth()
        val a = "a:1"; val b = "a:2"; val cash = "a:3"; val cc = "a:4"; val h1 = "h:1"; val h2 = "h:2"
        truth.start[a] = r(rnd.nextLong(10_000, 3_00_000)) + rnd.nextLong(0, 100)
        truth.start[b] = r(rnd.nextLong(1_000, 80_000)) + rnd.nextLong(0, 100)
        truth.start[cash] = r(rnd.nextLong(0, 5_000))
        truth.start[h1] = r(rnd.nextLong(0, 2_00_000))
        truth.start[h2] = r(rnd.nextLong(0, 3_00_000))

        val txns = ArrayList<Txn>()
        val msgs = ArrayList<Msg>()
        val h1pts = arrayListOf(Point(t0, truth.start[h1]!!))
        val h2pts = arrayListOf(Point(t0, truth.start[h2]!!))
        var cashAcct = Acct(3, "Cash", AccountKind.CASH, truth.start[cash], t0, hand = true, cash = true)
        var bankA = Acct(1, "Bank A", AccountKind.BANK, null, null, hand = false)
        var bankB = Acct(2, "Bank B", AccountKind.BANK, null, null, hand = false)
        var cardAcct = card
        var id = 0L
        var t = t0 + hour
        val used = HashSet<Long>()
        fun stamp(x: Long): Long { var v = x; while (!used.add(v)) v += 1_000; return v }
        fun bankKey(acct: Long) = "a:$acct"
        fun keyId(k: String) = k.removePrefix("a:").toLong()
        fun smsWithBalance(txnId: Long?, at: Long, debit: Boolean, acct: Long) = Msg(txnId, at, debit, acct, truth.at(bankKey(acct), at))
        var putIn = 0L
        var market = 0L
        // Every bank gets a balance in its first event, so it counts from the start.
        var seenA = false
        var seenB = false
        val putInAt = ArrayList<Pair<Long, Long>>()
        val marketAt = ArrayList<Pair<Long, Long>>()

        repeat(160) {
            t = stamp(t + rnd.nextLong(1, 600) * min + rnd.nextLong(0, 59_000))
            val acct = if (rnd.nextBoolean()) 1L else 2L
            val forceSms = (acct == 1L && !seenA) || (acct == 2L && !seenB)
            when (if (forceSms) 1 else rnd.nextInt(16)) {
                0 -> { // salary into A: posted by the app around the message, or saved from it
                    val x = r(rnd.nextLong(30_000, 90_000)) + rnd.nextLong(0, 100)
                    truth.changes += Triple(t, a, x)
                    val appAt = t + rnd.nextLong(-3 * hour, 3 * hour)
                    txns += Txn(++id, TxnType.INCOME, x, appAt, 1, null, "Salary", salary = true)
                    msgs += smsWithBalance(id, t, false, 1)
                    seenA = true
                }
                1 -> { // bank spend with a balance in its message
                    val x = r(rnd.nextLong(10, 9_000)) + rnd.nextLong(0, 100)
                    truth.changes += Triple(t, bankKey(acct), -x)
                    txns += Txn(++id, TxnType.EXPENSE, x, t + rnd.nextLong(-hour, hour), acct, null, "Shop")
                    msgs += smsWithBalance(id, t, true, acct)
                    if (acct == 1L) seenA = true else seenB = true
                }
                2 -> { // bank spend, message without a balance, or no message at all
                    val x = r(rnd.nextLong(10, 5_000))
                    truth.changes += Triple(t, bankKey(acct), -x)
                    txns += Txn(++id, TxnType.EXPENSE, x, t, acct, null, "Shop")
                    if (rnd.nextBoolean()) msgs += Msg(id, t, true, acct, null)
                }
                3 -> { // spend with no account: out of the salary account
                    val x = r(rnd.nextLong(10, 3_000))
                    truth.changes += Triple(t, a, -x)
                    txns += Txn(++id, TxnType.EXPENSE, x, t, null, null, "No account")
                }
                4 -> { // card spend
                    val x = r(rnd.nextLong(100, 12_000)) + rnd.nextLong(0, 100)
                    truth.changes += Triple(t, cc, -x)
                    txns += Txn(++id, TxnType.EXPENSE, x, t, 4, null, "Card shop")
                    msgs += Msg(id, t, true, 4, null)
                }
                5 -> { // card bill from A
                    val x = r(rnd.nextLong(100, 20_000))
                    val appAt = stamp(t + rnd.nextLong(0, 2 * hour))
                    truth.changes += Triple(t, a, -x)
                    // The card has no message of its own: its side counts when the app saved the payment.
                    truth.changes += Triple(appAt, cc, x)
                    txns += Txn(++id, TxnType.CARD_PAYMENT, x, appAt, 1, 4, "Card bill")
                    msgs += smsWithBalance(id, t, true, 1)
                    seenA = true
                }
                6 -> { // own transfer; the second message late, or missing
                    val from = acct
                    val to = 3 - acct
                    val x = r(rnd.nextLong(500, 50_000))
                    val late = rnd.nextBoolean()
                    val r2 = if (late) stamp(t + rnd.nextLong(1, 180) * min) else t
                    truth.changes += Triple(t, bankKey(from), -x)
                    truth.changes += Triple(r2, bankKey(to), x)
                    txns += Txn(++id, TxnType.TRANSFER, x, r2, from, to, "Own transfer")
                    msgs += smsWithBalance(id, t, true, from)
                    if (late) msgs += Msg(id, r2, false, to, null).copy(balancePaise = null)
                    if (from == 1L) seenA = true else seenB = true
                }
                7 -> { // SIP from A into fund 1
                    val x = r(rnd.nextLong(500, 10_000))
                    truth.changes += Triple(t, a, -x)
                    truth.changes += Triple(t, h1, x)
                    txns += Txn(++id, TxnType.TRANSFER, x, t, 1, null, "SIP")
                    msgs += smsWithBalance(id, t, true, 1)
                    h1pts += Point(t, truth.at(h1, t), x)
                    putIn += x; putInAt += t to x
                    seenA = true
                }
                8 -> { // PF cut from salary
                    val x = r(rnd.nextLong(1_000, 8_000))
                    truth.changes += Triple(t, h2, x)
                    h2pts += Point(t, truth.at(h2, t), x)
                    putIn += x; putInAt += t to x
                }
                9 -> { // value update
                    val x = r(rnd.nextLong(-5_000, 9_000))
                    truth.changes += Triple(t, h1, x)
                    h1pts += Point(t, truth.at(h1, t))
                    market += x; marketAt += t to x
                }
                10 -> { // balance typed by hand, now and then a little off
                    val off = if (rnd.nextInt(3) == 0) r(rnd.nextLong(-2_000, 2_000)) else 0L
                    val v = truth.at(bankKey(acct), t) + off
                    truth.sets += Triple(t, bankKey(acct), v)
                    if (acct == 1L) bankA = bankA.copy(balancePaise = v, balanceAt = t, hand = true) else bankB = bankB.copy(balancePaise = v, balanceAt = t, hand = true)
                }
                11 -> { // an old alert sent again
                    msgs += Msg(null, t, rnd.nextBoolean(), acct, r(rnd.nextLong(0, 1_00_000)), stale = true)
                }
                12 -> { // a message about an older day: the money moved then, the message came later
                    val x = r(rnd.nextLong(10, 2_000))
                    truth.changes += Triple(t, bankKey(acct), -x)
                    txns += Txn(++id, TxnType.EXPENSE, x, t, acct, null, "Late message")
                    msgs += Msg(id, t + 2 * day, true, acct, r(rnd.nextLong(0, 1_00_000)), stale = true)
                }
                13 -> { // cash: a spend, or money taken out of A
                    val x = r(rnd.nextLong(10, 2_000))
                    if (rnd.nextBoolean()) {
                        truth.changes += Triple(t, cash, -x)
                        txns += Txn(++id, TxnType.EXPENSE, x, t, 3, null, "Cash spend")
                    } else {
                        truth.changes += Triple(t, a, -x)
                        truth.changes += Triple(t, cash, x)
                        txns += Txn(++id, TxnType.TRANSFER, x, t, 1, 3, "ATM")
                    }
                }
                14 -> { // card dues typed by hand (never a credit: R14-1)
                    val dues = maxOf(0L, -truth.at(cc, t))
                    truth.sets += Triple(t, cc, -dues)
                    cardAcct = cardAcct.copy(balancePaise = dues, balanceAt = t, hand = true)
                }
                else -> { // a skipped instalment: nothing moves
                }
            }
        }
        // R14-1: the card never owes you money; whenever payments pass the spends it goes back to owing nothing.
        run {
            val ev = (truth.changes.filter { it.second == cc }.map { Triple(it.first, 0, it.third) } + truth.sets.filter { it.second == cc }.map { Triple(it.first, 1, it.third) })
                .groupBy { it.first }.toSortedMap()
            var v = truth.start[cc] ?: 0L
            for ((tm, g) in ev) {
                val ch = g.filter { it.second == 0 }
                v += ch.sumOf { it.third }
                g.lastOrNull { it.second == 1 }?.let { v = it.third }
                if (ch.isNotEmpty() && v > 0) { truth.clamps += Triple(tm, cc, 0L); v = 0 }
            }
        }
        val books = LedgerBuild.books(listOf(bankA, bankB, cashAcct, cardAcct), txns, msgs, listOf(Holding(1, "Fund", h1pts), Holding(2, "PF", h2pts)), salaryAccount = 1)
        // A hand-typed balance replaces the older ones only from its moment: keep earlier typed balances too.
        val ledger = Ledger(books)
        val keys = listOf(a, b, cash, cc, h1, h2)
        val end = t + day
        // Each account's value matches the made-up truth at many moments, and its change equals its own lines.
        val moments = (0 until 40).map { t0 + rnd.nextLong(0, end - t0) } + end
        for (m in moments) {
            for (k in keys) {
                // Hand balances earlier than the last one are not kept by the app (it stores the latest), so the
                // truth before the last typed balance is only checked where no typed balance was off.
                val handOff = truth.sets.any { it.second == k }
                if (handOff && m < (truth.sets.filter { it.second == k }.maxOf { it.first })) continue
                // R14-2: an account is known from its first balance; before it, it stays at that balance.
                val first = when (k) {
                    a, b -> listOfNotNull(
                        msgs.filter { it.accountId == keyId(k) && it.balancePaise != null && !it.stale }.minOfOrNull { it.receivedAt },
                        (if (k == a) bankA else bankB).balanceAt,
                    ).minOrNull()
                    else -> null
                }
                assertEquals(truth.at(k, if (first != null && m < first) first else m), ledger.value(k, m), "seed $seed $k at ${m - t0}")
            }
        }
        for (i in 0 until 30) {
            val f = t0 + rnd.nextLong(-day, end - t0)
            val to = f + rnd.nextLong(0, end - f + day)
            val lines = ledger.lines(f, to)
            assertEquals(ledger.netWorth(to) - ledger.netWorth(f), lines.sumOf { it.paise }, "seed $seed net worth")
            for (k in keys) assertEquals(ledger.value(k, to) - ledger.value(k, f), lines.filter { it.book == k }.sumOf { it.paise }, "seed $seed $k lines")
            val sums = LedgerSums.of(ledger, f, to)
            assertEquals(putInAt.filter { it.first > f && it.first <= to }.sumOf { it.second }, sums.putIn, "seed $seed put in")
            assertEquals(marketAt.filter { it.first > f && it.first <= to }.sumOf { it.second }, sums.market, "seed $seed market")
            assertEquals(sums.grew, sums.lines)
        }
        assertEquals(putIn, LedgerSums.of(ledger, t0, end).putIn)
        assertEquals(market, LedgerSums.of(ledger, t0, end).market)
    }

    // ---------- R11-11: Grew, Put in, Market ----------

    @Test fun `R11-11a put in counts only money paid in during the period, from a bank or from salary`() {
        val h = Holding(1, "Sample fund", listOf(Point(t0, r(2_00_000)), Point(t0 + day, r(2_05_000), r(5_000)), Point(t0 + 40 * day, r(2_10_000), r(5_000))))
        val l = Ledger(LedgerBuild.books(emptyList(), emptyList(), emptyList(), listOf(h), null))
        assertEquals(r(5_000), LedgerSums.of(l, t0, t0 + 30 * day).putIn)
        assertEquals(r(10_000), LedgerSums.of(l, t0 - day, t0 + 60 * day).putIn)
    }

    @Test fun `R11-11b market counts only value updates, and a starting value is neither put in nor growth`() {
        // Entered today at 3,00,000: no growth, nothing put in, and the past already has it.
        val today = t0 + 100 * day
        val h = Holding(1, "Entered today", listOf(Point(today, r(3_00_000))))
        val l = Ledger(LedgerBuild.books(emptyList(), emptyList(), emptyList(), listOf(h), null))
        val s = LedgerSums.of(l, t0, today + hour)
        assertEquals(0L, s.putIn)
        assertEquals(0L, s.market)
        assertEquals(0L, s.grew)
        assertEquals(r(3_00_000), l.netWorth(t0))
        val upd = Ledger(LedgerBuild.books(emptyList(), emptyList(), emptyList(), listOf(Holding(1, "F", listOf(Point(t0, r(1_00_000)), Point(t0 + day, r(1_04_000))))), null))
        assertEquals(r(4_000), LedgerSums.of(upd, t0, t0 + 2 * day).market)
        assertEquals(0L, LedgerSums.of(upd, t0, t0 + 2 * day).putIn)
    }

    @Test fun `R11-11b values recorded for older days before the holding was entered are market moves, its own value is not put in`() {
        // Entered today at 1,40,000 with 1,00,000 invested; values typed for older days afterwards (sample figures).
        val today = t0 + 400 * day
        val pts = listOf(
            Point(t0, r(1_00_000)), Point(t0 + 180 * day, r(1_10_000)), Point(t0 + 300 * day, r(1_20_000)),
            Point(t0 + 370 * day, r(1_30_000)), Point(today, r(1_40_000), r(1_00_000)),
        )
        val l = Ledger(LedgerBuild.books(emptyList(), emptyList(), emptyList(), listOf(Holding(1, "Sample index fund", pts, createdAt = today)), null))
        val three = LedgerSums.of(l, today - 90 * day, today + hour)
        assertEquals(r(20_000), three.market)
        assertEquals(0L, three.putIn)
        assertEquals(r(20_000), three.grew)
        assertEquals(r(40_000), LedgerSums.of(l, t0 - day, today + hour).market)
        assertEquals(r(1_40_000), l.value(LedgerBuild.holdingKey(1), today + hour))
    }

    @Test fun `R11-11a instalments due before the holding was entered are put in, and the value entered is not growth`() {
        // Entered today at 50,000; six monthly 1,800 instalments from months back were posted afterwards and carried
        // forward into today's value (sample figures).
        val today = t0 + 200 * day
        val pts = (0 until 6).map { Point(t0 + it * 30 * day, r(1_800) * (it + 1), r(1_800)) } + Point(today, r(50_000) + r(10_800), r(50_000))
        val l = Ledger(LedgerBuild.books(emptyList(), emptyList(), emptyList(), listOf(Holding(1, "Sample EPF", pts, createdAt = today)), null))
        val s = LedgerSums.of(l, t0 - day, today + hour)
        assertEquals(r(10_800), s.putIn)
        assertEquals(0L, s.market)
        assertEquals(s.putIn, s.grew)
        assertEquals(r(60_800), l.value(LedgerBuild.holdingKey(1), today + hour))
        assertEquals(r(50_000), l.value(LedgerBuild.holdingKey(1), t0 - day))
    }

    @Test fun `R11-11c grew is the change in net worth and equals the ledger total, and differs from put in when money only moved`() {
        val a = bank.copy(balancePaise = r(50_000), balanceAt = t0, hand = true)
        val sip = Txn(1, TxnType.TRANSFER, r(5_000), t0 + day, 1, null, "SIP")
        val h = Holding(1, "Fund", listOf(Point(t0, r(1_00_000)), Point(t0 + day, r(1_05_000), r(5_000))))
        val l = Ledger(LedgerBuild.books(listOf(a), listOf(sip), emptyList(), listOf(h), null))
        val s = LedgerSums.of(l, t0, t0 + 2 * day)
        assertEquals(0L, s.grew)
        assertEquals(s.grew, s.lines)
        assertEquals(r(5_000), s.putIn)
    }

    @Test fun `R11-10 the chart ends at the total and its figures come from the same ledger`() {
        val a = bank.copy(balancePaise = r(40_000), balanceAt = t0, hand = true)
        val today = LocalDate.of(2026, 12, 15)
        val nowMs = t0 + 400 * day
        val h = Holding(1, "Fund", listOf(Point(t0, r(1_00_000)), Point(t0 + 100 * day, r(1_06_000), r(5_000)), Point(nowMs - hour, r(3_00_000))))
        val sip = Txn(1, TxnType.TRANSFER, r(5_000), t0 + 100 * day, 1, null, "SIP")
        val l = Ledger(LedgerBuild.books(listOf(a), listOf(sip), emptyList(), listOf(h), null))
        val from = today.minusDays(400)
        val cuts = LedgerChart.days(from, today).map { d -> d to t0 + java.time.temporal.ChronoUnit.DAYS.between(from, d) * day }
        val line = LedgerChart.line(l, from, t0, cuts, today, nowMs)
        assertEquals(l.netWorth(nowMs), line.worth.last().second.paise)
        assertEquals(r(5_000), line.putIn.paise)
        assertEquals(r(1_000) + r(1_94_000), line.market.paise)
        assertEquals(line.grew.paise, l.netWorth(nowMs) - l.netWorth(t0))
        assertTrue(line.grew != line.putIn, "Grew and Put in are different figures")
        assertEquals(line.worth.first().second.paise - 0, line.base.first().second.paise)
    }

    @Test fun `R11-10 a holding entered today does not make the chart jump`() {
        val a = bank.copy(balancePaise = r(40_000), balanceAt = t0, hand = true)
        val today = t0 + 60 * day
        val h = Holding(1, "Entered today", listOf(Point(today, r(2_50_000))))
        val l = Ledger(LedgerBuild.books(listOf(a), emptyList(), emptyList(), listOf(h), null))
        val points = Ledger.points(l, (0..60).map { t0 + it * day })
        assertTrue(points.zipWithNext().all { (x, y) -> x == y }, "flat line, no jump at the end")
        assertEquals(r(2_90_000), points.last())
    }

    // ---------- R11-12: card dues ----------

    @Test fun `R11-12a unpaid credit card spends count as owed in net worth`() {
        val a = bank.copy(balancePaise = r(50_000), balanceAt = t0, hand = true)
        val txns = listOf(Txn(1, TxnType.EXPENSE, r(3_000), t0 + day, 4, null, "Card shop"), Txn(2, TxnType.REFUND, r(500), t0 + 2 * day, 4, null, "Refund"))
        val l = Ledger(LedgerBuild.books(listOf(a, card), txns, emptyList(), emptyList(), null))
        assertEquals(-r(2_500), l.value("a:4", t0 + 3 * day))
        assertEquals(r(47_500), l.netWorth(t0 + 3 * day))
        assertEquals(Why.CARD_SPEND, l.lines(t0, t0 + 3 * day).first().why)
        // A due typed by hand wins from its moment.
        val typed = card.copy(balancePaise = r(4_000), balanceAt = t0 + 4 * day, hand = true)
        assertEquals(-r(4_000), Ledger(LedgerBuild.books(listOf(typed), txns, emptyList(), emptyList(), null)).value("a:4", t0 + 5 * day))
    }

    @Test fun `R11-12b paying the card bill from a bank does not change net worth`() {
        val a = bank.copy(balancePaise = r(50_000), balanceAt = t0, hand = true)
        val txns = listOf(
            Txn(1, TxnType.EXPENSE, r(3_000), t0 + day, 4, null, "Card shop"),
            Txn(2, TxnType.CARD_PAYMENT, r(3_000), t0 + 5 * day, 1, 4, "Card bill"),
        )
        val msgs = listOf(Msg(2, t0 + 5 * day - hour, true, 1, r(47_000)))
        val l = Ledger(LedgerBuild.books(listOf(a, card), txns, msgs, emptyList(), null))
        assertEquals(l.netWorth(t0 + 4 * day), l.netWorth(t0 + 6 * day))
        assertEquals(0L, l.value("a:4", t0 + 6 * day))
        assertEquals(r(47_000), l.value("a:1", t0 + 6 * day))
        assertEquals(0L, l.lines(t0 + 4 * day, t0 + 6 * day).sumOf { it.paise })
    }

    @Test fun `R11-12a card spends before the settled point are taken as paid and still reconcile`() {
        val a = bank.copy(balancePaise = r(50_000), balanceAt = t0, hand = true)
        val c = card.copy(settledBefore = t0 + 10 * day)
        val txns = listOf(
            Txn(1, TxnType.EXPENSE, r(9_000), t0 + day, 4, null, "Old card shop"),
            Txn(2, TxnType.EXPENSE, r(1_200), t0 + 12 * day, 4, null, "New card shop"),
        )
        val l = Ledger(LedgerBuild.books(listOf(a, c), txns, emptyList(), emptyList(), null))
        assertEquals(-r(1_200), l.value("a:4", t0 + 13 * day))
        val sums = LedgerSums.of(l, t0 - day, t0 + 13 * day)
        assertEquals(sums.end - sums.start, sums.lines)
        assertEquals(0L, l.value("a:4", t0 + 5 * day))
        assertTrue(l.lines(t0 - day, t0 + 13 * day).none { it.label == "Old card shop" })
    }

    // ---------- R11-5, R11-13, R11-14, R11-15, R11-9 ----------

    @Test fun `R11-5a every wealth type has its own colour`() {
        val types = listOf("Bank account", "Cash", "Mutual funds", "Fixed deposit", "Recurring deposit", "Stocks", "Gold", "PPF", "EPF", "NPS", "Property")
        val m = TypeColours.assign(types)
        assertEquals(types.size, m.values.toSet().size)
        assertTrue(m["Mutual funds"] != m["Bank account"])
        assertTrue(m["Fixed deposit"] != m["Cash"])
        // The same set in another order gives the same colours.
        assertEquals(m.toSortedMap(), TypeColours.assign(types.reversed()).toSortedMap())
    }

    @Test fun `R11-5a twenty-two built-in types and more each get their own colour`() {
        val names = listOf("Bank account", "Cash", "Savings account", "Mutual fund or SIP", "Fixed deposit", "Recurring deposit",
            "Stocks", "Gold or silver", "Sovereign gold bonds", "PPF", "EPF and VPF", "NPS", "Property", "Cash at home",
            "Insurance with returns", "Money lent", "Post office schemes", "Corporate bonds", "Government bonds", "P2P lending",
            "Crypto", "Sample art", "Sample watches", "Sample stamps", "Sample wine", "Sample cars", "Sample coins")
        val m = app.trackit.core.wealth.TypeColours.assign(names)
        val colours = names.map { app.trackit.core.wealth.TypeColours.colour(m.getValue(it)) }
        assertEquals(names.size, colours.distinct().size)
    }

    private fun closest(m: Map<String, Int>): Double {
        val cs = m.values.map { TypeColours.colour(it) }
        return cs.indices.flatMap { i -> (i + 1 until cs.size).map { j -> TypeColours.distance(cs[i], cs[j]) } }.minOrNull() ?: 999.0
    }

    @Test fun `R11-5a types shown together look clearly different, not just different codes`() {
        // A 14-type wealth like a real one (sample names), the 11 common kinds, and all 22 built-ins.
        val fourteen = listOf("Bank account", "ETFs", "Corporate bonds", "Savings account", "Recurring deposit", "Post office schemes",
            "Mutual fund or SIP", "Money lent", "Fixed deposit", "Cash at home", "Cash", "Gold or silver", "PPF", "EPF and VPF")
        val eleven = listOf("Bank account", "Cash", "Mutual funds", "Fixed deposit", "Recurring deposit", "Stocks", "Gold", "PPF", "EPF", "NPS", "Property")
        val all22 = listOf("Bank account", "Cash", "Savings account", "Mutual fund or SIP", "Fixed deposit", "Recurring deposit",
            "Stocks", "Gold or silver", "Sovereign gold bonds", "PPF", "EPF and VPF", "NPS", "Property", "Cash at home",
            "Insurance with returns", "Money lent", "Post office schemes", "Corporate bonds", "Government bonds", "P2P lending", "Crypto", "Sample art")
        assertTrue(closest(TypeColours.assign(eleven)) >= 35.0, "11 kinds: ${closest(TypeColours.assign(eleven))}")
        assertTrue(closest(TypeColours.assign(fourteen)) >= TypeColours.CLEAR, "14 types: ${closest(TypeColours.assign(fourteen))}")
        assertTrue(closest(TypeColours.assign(all22)) >= 22.0, "22 types: ${closest(TypeColours.assign(all22))}")
        // The pairs the owner pointed at: mutual funds vs bank account, fixed deposit vs cash.
        val m = TypeColours.assign(fourteen)
        fun d(a: String, b: String) = TypeColours.distance(TypeColours.colour(m.getValue(a)), TypeColours.colour(m.getValue(b)))
        assertTrue(d("Mutual fund or SIP", "Bank account") >= TypeColours.CLEAR)
        assertTrue(d("Fixed deposit", "Cash") >= TypeColours.CLEAR)
        assertTrue(d("Fixed deposit", "Savings account") >= TypeColours.CLEAR)
        assertTrue(d("Recurring deposit", "Mutual fund or SIP") >= TypeColours.CLEAR)
        assertEquals(m.toSortedMap(), TypeColours.assign(fourteen.shuffled(java.util.Random(7))).toSortedMap())
    }

    @Test fun `R11-5b a type the owner adds gets a colour no other type has`() {
        val types = listOf("Bank account", "Mutual funds", "Fixed deposit", "Cash", "My chit fund", "Watches")
        val m = TypeColours.assign(types)
        assertEquals(types.size, m.values.toSet().size)
        assertFalse(m["My chit fund"] == m["Mutual funds"])
    }

    @Test fun `R11-13 liquid and ultra short funds are taken out the next working day`() {
        assertEquals(1, Liquidity.defaultDays("Mutual funds", "Sample Liquid Fund Direct Growth"))
        assertEquals(1, Liquidity.defaultDays("Mutual funds", "Sample Ultra Short Duration Fund"))
        assertEquals(1, Liquidity.defaultDays("Liquid fund"))
        assertEquals(3, Liquidity.defaultDays("Mutual funds", "Sample Flexi Cap Fund"))
        assertEquals("Next working day", Liquidity.label(1))
    }

    @Test fun `R11-14 bank accounts take the bank colour, never the fund one`() {
        assertEquals(0, TypeColours.preferred("Bank account"))
        assertEquals(1, TypeColours.preferred("Mutual funds"))
    }

    @Test fun `R11-15 first day, last day, first working day and last working day come first in the day picker`() {
        assertEquals(listOf(1, DayRule.LAST_DAY, DayRule.FIRST_WORKING, DayRule.LAST_WORKING), DayRule.choices.take(4))
        assertEquals(34, DayRule.choices.size)
        assertEquals((2..31).toList(), DayRule.choices.drop(4))
        assertEquals("first day (1st)", DayRule.label(1))
    }

    @Test fun `R11-9c skipped instalments post nothing and start again after the end date`() {
        val s = Schedule(start = LocalDate.of(2027, 1, 5), dayOfMonth = 5)
        val all = Recurrence.dueDates(s, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31))
        val windows = SkipWindows.parse(SkipWindows.format(listOf(SkipWindow(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 8, 31)))))
        val left = SkipWindows.without(windows, all)
        assertEquals(listOf(1, 2, 9, 10, 11, 12), left.map { it.monthValue })
        assertTrue(SkipWindows.skipped(windows, LocalDate.of(2027, 8, 31)))
        assertFalse(SkipWindows.skipped(windows, LocalDate.of(2027, 9, 1)))
    }

    @Test fun `R11-9a skip dates are kept per repeating item and come back sorted`() {
        val text = "2027-09-01..2027-09-30;2027-01-10..2027-01-20;junk"
        val l = SkipWindows.parse(text)
        assertEquals(2, l.size)
        assertEquals(LocalDate.of(2027, 1, 10), l.first().start)
        assertEquals("2027-01-10..2027-01-20;2027-09-01..2027-09-30", SkipWindows.format(l))
        assertEquals("skip.r.7", SkipWindows.keyFor(7))
        assertEquals("skip.g.3", SkipWindows.keyForGoal(3))
    }

    @Test fun `R11-8a every line has its reason and its account`() {
        val a = bank.copy(balancePaise = r(10_000), balanceAt = t0, hand = true)
        val txns = listOf(Txn(5, TxnType.EXPENSE, r(100), t0 + hour, 1, null, "Tea"), Txn(6, TxnType.INCOME, r(48_000), t0 + 2 * hour, 1, null, "Salary", salary = true))
        val lines = Ledger(LedgerBuild.books(listOf(a), txns, emptyList(), emptyList(), null)).lines(t0, t0 + day)
        assertEquals(listOf(Why.SPEND, Why.SALARY), lines.map { it.why })
        assertTrue(lines.all { it.accountId == 1L && it.bookName == a.name && it.txnId != null })
        assertEquals(AnchorKind.HAND, LedgerBuild.books(listOf(a), txns, emptyList(), emptyList(), null).single().anchors.single().kind)
    }
}
