package app.trackit.core.insights

import app.trackit.core.model.Money
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun r(n: Long) = Money.ofRupees(n)
private fun ms(d: String, h: Int = 12) = LocalDate.parse(d).atTime(h, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

/** R2-14 */
class DuplicateGuardTest {
    private val saved = listOf(
        DupCandidate(1, accountId = 2, amount = r(22_000), atMillis = ms("2026-07-01"), expense = true),
        DupCandidate(2, accountId = 1, amount = r(455), atMillis = ms("2026-07-20"), expense = true),
        DupCandidate(3, accountId = 1, amount = r(455), atMillis = ms("2026-07-23"), expense = true),
    )

    @Test fun sameAccountAmountWithinTwoDays() {
        assertEquals(1L, DuplicateGuard.find(2, r(22_000), ms("2026-07-02", 9), true, saved)?.id)
        assertEquals(2L, DuplicateGuard.find(1, r(455), ms("2026-07-21"), true, saved)?.id)
        // The closest in time wins.
        assertEquals(3L, DuplicateGuard.find(1, r(455), ms("2026-07-22", 20), true, saved)?.id)
    }

    @Test fun notADuplicate() {
        assertNull(DuplicateGuard.find(2, r(22_000), ms("2026-07-04"), true, saved)) // 3 days later
        assertNull(DuplicateGuard.find(3, r(22_000), ms("2026-07-01"), true, saved)) // other account
        assertNull(DuplicateGuard.find(2, r(22_001), ms("2026-07-01"), true, saved)) // other amount
        assertNull(DuplicateGuard.find(2, r(22_000), ms("2026-07-01"), false, saved)) // money in, not out
        assertNull(DuplicateGuard.find(1, r(455), ms("2026-07-20"), true, saved, exclude = setOf(2, 3)))
    }
}

/** R2-5: 5000 → spend 300 → ATM 2000 → delete the spend → … */
class CashWalletTest {
    @Test fun balanceFollowsEveryChange() {
        val moves = mutableListOf<CashMove>()
        val opening = r(5_000)
        assertEquals(r(5_000), CashWallet.balance(opening, moves))
        moves += CashMove(-r(300))
        assertEquals(r(4_700), CashWallet.balance(opening, moves))
        moves += CashMove(r(2_000)) // ATM withdrawal into cash
        assertEquals(r(6_700), CashWallet.balance(opening, moves))
        moves.removeAt(0) // the spend is deleted
        assertEquals(r(7_000), CashWallet.balance(opening, moves))
    }
}

/** R2-6 */
class NetWorthPartsTest {
    private val d = LocalDate.parse("2026-09-10")
    private val parts = listOf(
        NetWorthPart("SBI 6630", PartKind.ACCOUNT, r(80_000), PartSource.SMS, d),
        NetWorthPart("Kotak 1188", PartKind.ACCOUNT, null, PartSource.NONE, null),
        NetWorthPart("Cash", PartKind.CASH, r(3_200), PartSource.COMPUTED, d),
        NetWorthPart("Index fund", PartKind.HOLDING, r(1_50_000), PartSource.HOLDING, d),
        NetWorthPart("HDFC Card 4417", PartKind.CARD_DUE, r(12_000), PartSource.HAND, d),
    )

    @Test fun totalIsTheSumOfItsParts() {
        assertEquals(r(80_000 + 3_200 + 1_50_000 - 12_000), NetWorth.total(parts))
    }

    @Test fun unknownBalanceAddsNothingAndGoesLast() {
        val o = NetWorth.ordered(parts)
        assertEquals("Kotak 1188", o.last().name)
        assertEquals("Index fund", o.first().name)
        assertEquals(Money.ZERO, o.last().signed)
    }
}

/** R2-7 */
class GrowthTest {
    private val today = LocalDate.parse("2026-09-30")

    @Test fun noHistory() {
        val g = SnapshotGrowth.of(emptyList(), today)
        assertFalse(g.enough); assertNull(g.change); assertNull(g.percent)
        val week = (0..6L).map { today.minusDays(it) to r(1_00_000) }
        assertFalse(SnapshotGrowth.of(week, today).enough)
    }

    @Test fun withHistory() {
        val pts = listOf(today.minusDays(60) to r(1_00_000), today.minusDays(30) to r(1_05_000), today to r(1_10_000))
        val g = SnapshotGrowth.of(pts, today)
        assertTrue(g.enough)
        assertEquals(r(10_000), g.change)
        assertEquals(10, g.percent)
        assertEquals(r(5_000), SnapshotGrowth.of(pts, today, window = 40).change)
    }
}

/** R2-15 */
class FixedCostsTest {
    private val today = LocalDate.parse("2026-10-05")
    private fun sp(key: String, cat: Long?, d: String, amt: Long) = SpendPoint(key, key, cat, LocalDate.parse(d), r(amt))

    @Test fun repeatsPlusFixedCategories() {
        val spends = listOf(
            sp("electric", 7, "2026-07-10", 1_200), sp("electric", 7, "2026-08-10", 1_500), sp("electric", 7, "2026-09-10", 1_800),
            sp("rent", 1, "2026-09-01", 22_000), sp("food", 3, "2026-09-03", 5_000),
        )
        val f = Fixed.costs(listOf(RepeatCost("Rent", 1, r(22_000)), RepeatCost("Netflix", 9, r(649))), setOf(1, 7), spends, today)
        assertEquals(r(22_649), f.fromRepeats)
        assertEquals(r(1_500), f.fromCategories) // electricity averaged; rent is already a repeat
        assertEquals(r(24_149), f.total)
        assertEquals(r(1_500), f.byCategory[7])
    }

    @Test fun finderSuggestsMonthlyRepeats() {
        val spends = listOf(
            sp("green leaf apartments", 1, "2026-06-01", 22_000), sp("green leaf apartments", 1, "2026-07-01", 22_000),
            sp("green leaf apartments", 1, "2026-08-01", 22_000), sp("green leaf apartments", 1, "2026-09-02", 22_000),
            sp("openai", 5, "2026-07-22", 1_700), sp("openai", 5, "2026-08-22", 1_700), sp("openai", 5, "2026-09-22", 3_400),
            sp("zepto", 2, "2026-07-20", 455), sp("zepto", 2, "2026-09-02", 810),
        )
        val s = RecurringFinder.find(spends, today)
        assertEquals(listOf("green leaf apartments"), s.map { it.key }) // openai's amount changed; zepto is twice
        assertEquals(1, s.single().dayOfMonth)
        assertEquals(r(22_000), s.single().amount)
        assertTrue(RecurringFinder.find(spends, today, known = setOf("green leaf apartments")).isEmpty())
    }

    @Test fun insightsShowWhatWentUp() {
        val spends = listOf(
            sp("openai", 5, "2026-07-22", 1_700), sp("openai", 5, "2026-08-22", 1_700), sp("openai", 5, "2026-09-22", 3_400),
            sp("rent", 1, "2026-07-01", 22_000), sp("rent", 1, "2026-08-01", 22_000), sp("rent", 1, "2026-09-01", 22_000),
        )
        val v = Insights.of(spends, mapOf(5L to "AI tools", 1L to "Rent"), today)
        assertEquals("Rent", v.trends.first().name)
        assertEquals(listOf("AI tools"), v.goingUp.map { it.name })
        assertEquals(100, v.goingUp.single().changePercent)
        assertTrue(v.ideas.first().startsWith("AI tools cost ₹3,400 last month, up from ₹1,700 in July"), v.ideas.first())
    }
}
