package app.trackit.core.round14

import app.trackit.core.ledger.Ledger
import app.trackit.core.ledger.LedgerBuild
import app.trackit.core.ledger.LedgerBuild.Acct
import app.trackit.core.ledger.LedgerBuild.Holding
import app.trackit.core.ledger.LedgerBuild.Msg
import app.trackit.core.ledger.LedgerBuild.Point
import app.trackit.core.ledger.LedgerBuild.Txn
import app.trackit.core.ledger.LedgerSums
import app.trackit.core.ledger.Why
import app.trackit.core.model.AccountKind
import app.trackit.core.model.TxnType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Round 14: what is owed on credit cards comes off net worth, never as a credit, and net worth history starts where
 * every account's balance was known. Every amount here is a sample, not the owner's data.
 */
class Round14CoreTest {
    private fun r(rupees: Long) = rupees * 100
    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val t0 = 1_785_000_000_000L
    private val bank = Acct(1, "Sample Bank 1111", AccountKind.BANK, r(1_00_000), t0, hand = true)
    private val card = Acct(4, "Sample Card 4417", AccountKind.CREDIT_CARD, null, null, hand = false)
    private fun spend(id: Long, rs: Long, at: Long, acct: Long) = Txn(id, TxnType.EXPENSE, r(rs), at, acct, null, "Sample shop")
    private fun bill(id: Long, rs: Long, at: Long, from: Long?) = Txn(id, TxnType.CARD_PAYMENT, r(rs), at, from, 4, "Sample card bill")
    private fun ledger(accts: List<Acct>, txns: List<Txn>, msgs: List<Msg> = emptyList(), holdings: List<Holding> = emptyList()) =
        Ledger(LedgerBuild.books(accts, txns, msgs, holdings, null))

    // ---------- R14-1: cards ----------

    @Test fun `R14-1a a card owes its spends, and paying the bill leaves net worth the same`() {
        val l = ledger(listOf(bank, card), listOf(spend(1, 4_000, t0 + day, 4), spend(2, 1_500, t0 + 2 * day, 4), bill(3, 5_500, t0 + 3 * day, 1)))
        assertEquals(-r(5_500), l.value("a:4", t0 + 2 * day + hour))
        assertEquals(r(1_00_000) - r(5_500), l.netWorth(t0 + 2 * day + hour))
        assertEquals(0L, l.value("a:4", t0 + 4 * day))
        assertEquals(l.netWorth(t0 + 2 * day + hour), l.netWorth(t0 + 4 * day))
    }

    @Test fun `R14-1b a bill counted twice, or one for spends the app never saw, never puts the card in credit`() {
        // The bank side once, the card side twice (a second copy with no bank side), as an import can leave it.
        val txns = listOf(
            spend(1, 10_000, t0 + day, 4), bill(2, 10_000, t0 + 2 * day, 1),
            Txn(3, TxnType.CARD_PAYMENT, r(10_000), t0 + 2 * day + min, null, 4, "Sample card bill again"),
            // Then a bill for spends saved nowhere.
            bill(4, 3_000, t0 + 5 * day, 1),
        )
        val l = ledger(listOf(bank, card), txns)
        for (k in 0..8) assertTrue(l.value("a:4", t0 + k * day) <= 0L, "day $k ${l.value("a:4", t0 + k * day)}")
        // Net worth is the bank less what was really spent: the copy adds nothing.
        assertEquals(r(1_00_000) - r(10_000), l.netWorth(t0 + 3 * day))
        assertEquals(r(1_00_000) - r(13_000), l.netWorth(t0 + 6 * day))
        val lines = l.lines(t0, t0 + 6 * day)
        assertEquals(l.netWorth(t0 + 6 * day) - l.netWorth(t0), lines.sumOf { it.paise })
        val extra = lines.filter { it.why == Why.ASSUMED }
        assertEquals(listOf(-r(10_000), -r(3_000)), extra.map { it.paise })
        assertTrue(extra.all { it.label == "Bill paid was more than the spends recorded" })
    }

    @Test fun `R14-1c spends taken as paid before last month do not leave a later bill as credit`() {
        // The round 11 rule dropped the old spends but kept the bill that paid them, so the card showed money owed to you.
        val settled = t0 + 30 * day
        val c = card.copy(settledBefore = settled)
        val txns = listOf(spend(1, 20_000, t0 + 20 * day, 4), bill(2, 20_000, settled + 5 * day, 1), spend(3, 2_000, settled + 6 * day, 4))
        val l = ledger(listOf(bank, c), txns)
        assertEquals(0L, l.value("a:4", settled + 5 * day + hour))
        assertEquals(-r(2_000), l.value("a:4", settled + 7 * day))
        assertTrue((0..60).all { l.value("a:4", t0 + it * day) <= 0L })
    }

    @Test fun `R14-1d a due typed by hand stands, with later spends and payments on top`() {
        val typed = t0 + 10 * day
        val c = card.copy(balancePaise = r(7_250), balanceAt = typed, hand = true)
        val txns = listOf(spend(1, 3_000, t0 + day, 4), spend(2, 1_000, typed + hour, 4), bill(3, 5_000, typed + day, 1))
        val l = ledger(listOf(bank, c), txns)
        assertEquals(-r(7_250), l.value("a:4", typed))
        assertEquals(-r(8_250), l.value("a:4", typed + 2 * hour))
        assertEquals(-r(3_250), l.value("a:4", typed + 2 * day))
        // Before the typed due the card stays at it, and the older spend changes nothing.
        assertEquals(-r(7_250), l.value("a:4", t0 + 2 * day))
    }

    @Test fun `R14-1a random card spends, refunds and bills, some counted twice, agree to the paisa and never go into credit`() {
        repeat(200) { seed ->
            val rnd = Random(seed)
            val txns = ArrayList<Txn>()
            var t = t0 + hour
            var want = 0L // what is owed, never below zero
            var id = 0L
            repeat(60) {
                t += rnd.nextLong(1, 48) * hour
                val x = r(rnd.nextLong(100, 20_000))
                when (rnd.nextInt(4)) {
                    0, 1 -> { txns += spend(++id, x / 100, t, 4); want += x }
                    2 -> { txns += Txn(++id, TxnType.REFUND, x, t, 4, null, "Sample refund"); want = maxOf(0L, want - x) }
                    else -> {
                        txns += bill(++id, x / 100, t, 1); want = maxOf(0L, want - x)
                        // A copy is money in like any payment; it can only lower what is owed, never below nothing.
                        if (rnd.nextBoolean()) { t += min; txns += Txn(++id, TxnType.CARD_PAYMENT, x, t, null, 4, "Copy"); want = maxOf(0L, want - x) }
                    }
                }
            }
            val l = ledger(listOf(bank, card), txns)
            assertEquals(-want, l.value("a:4", t + day), "seed $seed")
            val f = t0 + rnd.nextLong(0, t - t0)
            assertEquals(l.netWorth(t + day) - l.netWorth(f), l.lines(f, t + day).sumOf { it.paise }, "seed $seed lines")
        }
    }

    // ---------- R14-2: where net worth history starts ----------

    @Test fun `R14-2a activity before an account's first balance changes nothing, so the start is never made up`() {
        // A sample of the shape that went wrong: a year of salary and moves in, with investments and money sent to
        // people never recorded, then a balance typed in December. Worked back, the bank started far below zero.
        val typed = t0 + 400 * day
        val b = bank.copy(balancePaise = r(1_80_000), balanceAt = typed)
        val txns = ArrayList<Txn>()
        for (m in 0 until 13) {
            txns += Txn(100L + m, TxnType.INCOME, r(60_000), t0 + m * 30 * day, 1, null, "Sample salary", salary = true)
            txns += Txn(200L + m, TxnType.TRANSFER, r(25_000), t0 + m * 30 * day + day, null, 1, "Sample money in")
            txns += spend(300L + m, 9_000, t0 + m * 30 * day + 2 * day, 1)
        }
        txns += spend(999, 2_000, typed + day, 1)
        val l = ledger(listOf(b), txns)
        assertEquals(r(1_80_000), l.netWorth(t0))
        assertEquals(r(1_78_000), l.netWorth(typed + 2 * day))
        val s = LedgerSums.of(l, t0 - day, typed + 2 * day)
        assertEquals(-r(2_000), s.grew)
        assertEquals(s.grew, s.lines)
        assertTrue(l.lines(t0 - day, typed).isEmpty())
    }

    @Test fun `R14-2b known from is the latest first balance among accounts with earlier activity`() {
        val b1 = bank.copy(balanceAt = t0 + 50 * day)
        val b2 = Acct(2, "Other Bank 2222", AccountKind.BANK, r(5_000), t0 + 80 * day, hand = true)
        val b3 = Acct(3, "New Bank 3333", AccountKind.BANK, r(9_000), t0 + 200 * day, hand = true) // nothing before its balance
        val txns = listOf(spend(1, 100, t0 + day, 1), spend(2, 100, t0 + 2 * day, 2), spend(3, 100, t0 + 201 * day, 3), spend(4, 100, t0 + day, 4))
        val l = ledger(listOf(b1, b2, b3, card), txns)
        assertEquals(t0 + 80 * day, l.knownFrom())
        // With every account known from its first entry, nothing is cut.
        assertNull(ledger(listOf(bank.copy(balanceAt = t0)), listOf(spend(1, 100, t0 + day, 1))).knownFrom())
    }

    @Test fun `R14-2c Grew is today's net worth less the start, and the lines add up to it exactly`() {
        val rnd = Random(14)
        repeat(100) { seed ->
            val first = t0 + rnd.nextLong(0, 100) * day
            val b = bank.copy(balancePaise = r(rnd.nextLong(1_000, 5_00_000)), balanceAt = first)
            val txns = (1..40).map { i ->
                val at = t0 + rnd.nextLong(0, 200) * day + i
                if (rnd.nextBoolean()) spend(i.toLong(), rnd.nextLong(10, 9_000), at, 1) else Txn(i.toLong(), TxnType.INCOME, r(rnd.nextLong(10, 9_000)), at, 1, null, "Sample in")
            }
            val msgs = (1..5).map { Msg(null, first + rnd.nextLong(1, 100) * day, false, 1, r(rnd.nextLong(0, 5_00_000))) }
            val l = ledger(listOf(b, card.copy(settledBefore = first)), txns + listOf(spend(500, 700, first + day, 4)), msgs)
            val from = maxOf(t0 - day, l.knownFrom() ?: t0 - day)
            val s = LedgerSums.of(l, from, t0 + 300 * day)
            assertEquals(s.end - s.start, s.lines, "seed $seed")
            assertEquals(l.netWorth(t0 + 300 * day) - l.netWorth(from), s.grew, "seed $seed")
        }
    }

    @Test fun `R14-2d a holding entered later still counts from the value it was entered with`() {
        val entered = t0 + 300 * day
        val h = Holding(1, "Sample fund", listOf(Point(entered, r(2_50_000))), createdAt = entered)
        val l = ledger(listOf(bank), listOf(spend(1, 1_000, t0 + day, 1)), holdings = listOf(h))
        assertEquals(r(1_00_000) + r(2_50_000), l.netWorth(t0))
        assertEquals(0L, LedgerSums.of(l, t0, entered + day).market)
        assertEquals(0L, LedgerSums.of(l, t0, entered + day).putIn)
    }
}
