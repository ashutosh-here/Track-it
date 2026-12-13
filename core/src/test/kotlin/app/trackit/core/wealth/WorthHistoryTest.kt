package app.trackit.core.wealth

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class WorthHistoryTest {
    private fun ms(d: String) = LocalDate.parse(d).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun cut(d: String) = LocalDate.parse(d) to ms(LocalDate.parse(d).plusDays(1).toString())
    private val cuts = listOf(cut("2026-08-31"), cut("2026-09-30"), cut("2026-10-31"), cut("2026-11-30"))

    @Test
    fun banksStartFromTheNearestKnownBalance() {
        // Salary account: ₹1,00,000 on 10 Sep, ₹1,40,000 on 2 Nov; ₹30,000 rent paid on 1 Oct and ₹70,000 salary on 1 Nov.
        val salary = WorthHistory.Bank(
            listOf(WorthHistory.Reading(ms("2026-09-10"), 1_00_000_00), WorthHistory.Reading(ms("2026-11-02"), 1_40_000_00)),
            listOf(ms("2026-08-20") to -5_000_00L, ms("2026-10-01") to -30_000_00L, ms("2026-11-01") to 70_000_00L),
        )
        val p = WorthHistory.points(cuts, listOf(salary), emptyList(), emptyList())
        assertEquals(cuts.map { it.first }, p.map { it.first })
        // August is worked back from 10 Sep; the 20 Aug spend is before the cut, so it does not change it.
        assertEquals(listOf(1_00_000_00L, 1_00_000_00L, 70_000_00L, 1_40_000_00L), p.map { it.second })
    }

    @Test
    fun incomeNeverMakesUpGrowth() {
        // A credit counted as income elsewhere (another account, or none) never changes this account's line.
        val bank = WorthHistory.Bank(listOf(WorthHistory.Reading(ms("2026-08-20"), 50_000_00), WorthHistory.Reading(ms("2026-11-20"), 52_000_00)))
        val p = WorthHistory.points(cuts, listOf(bank), emptyList(), emptyList())
        assertEquals(listOf(50_000_00L, 50_000_00L, 50_000_00L, 52_000_00L), p.map { it.second })
    }

    @Test
    fun cashAndCardDuesAreWorkedBackNeverBelowZero() {
        // Cash is ₹5,000 on 15 Nov; ₹2,000 came out of the ATM on 10 Nov and ₹1,000 was spent on 20 Oct.
        val cash = WorthHistory.Worked(5_000_00, ms("2026-11-15"), listOf(ms("2026-11-10") to 2_000_00L, ms("2026-10-20") to -1_000_00L))
        assertEquals(3_000_00L, WorthHistory.workedBack(cash, cut("2026-10-31").second))
        assertEquals(4_000_00L, WorthHistory.workedBack(cash, cut("2026-09-30").second))
        // After the day it was set, later movements count forward.
        val later = WorthHistory.Worked(5_000_00, ms("2026-09-15"), listOf(ms("2026-10-02") to -7_000_00L))
        assertEquals(0L, WorthHistory.workedBack(later, cut("2026-10-31").second))
        // A card due of ₹10,000 takes away.
        val card = WorthHistory.Worked(10_000_00, ms("2026-11-30"), emptyList(), owed = true)
        val p = WorthHistory.points(listOf(cut("2026-10-31")), emptyList(), listOf(card), emptyList())
        assertEquals(-10_000_00L, p.single().second)
    }

    @Test
    fun anInvestmentAddedTodayIsNotGrowth() {
        val fund = WorthHistory.Holding(listOf(LocalDate.parse("2026-12-10") to 3_00_000_00L))
        val p = WorthHistory.points(cuts, emptyList(), emptyList(), listOf(fund))
        assertEquals(setOf(3_00_000_00L), p.map { it.second }.toSet())
        val fd = WorthHistory.Holding(listOf(LocalDate.parse("2026-09-01") to 1_00_000_00L, LocalDate.parse("2026-11-01") to 1_02_000_00L))
        val q = WorthHistory.points(cuts, emptyList(), emptyList(), listOf(fd))
        assertEquals(listOf(1_00_000_00L, 1_00_000_00L, 1_00_000_00L, 1_02_000_00L), q.map { it.second })
    }
}
