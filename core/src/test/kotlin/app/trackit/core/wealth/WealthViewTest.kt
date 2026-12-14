package app.trackit.core.wealth

import app.trackit.core.model.Money
import app.trackit.core.period.DateRange
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WealthViewTest {
    private fun r(n: Long) = Money.ofRupees(n)
    private fun d(s: String) = LocalDate.parse(s)
    private val sip = HoldingInfo(1, "Index fund", "Mutual fund or SIP", "Market", false, r(30_000))
    private val fd = HoldingInfo(2, "Bank FD", "Fixed deposit", "Cash and deposits", true, r(50_000))
    private val ppf = HoldingInfo(3, "PPF", "PPF", "Retirement", false, r(10_000))
    private val points = listOf(
        ValuePoint(1, d("2026-08-31"), r(20_000), r(20_000)),
        ValuePoint(1, d("2026-10-05"), r(31_000), r(10_000)),
        ValuePoint(1, d("2026-12-01"), r(36_000)),
        ValuePoint(2, d("2026-06-01"), r(50_000), r(50_000)),
        ValuePoint(2, d("2026-12-01"), r(52_000)),
        ValuePoint(3, d("2026-11-15"), r(10_000), r(10_000)),
    )

    @Test fun periodStartAndEndAndPerHoldingChange() {
        val v = WealthView.of(listOf(sip, fd, ppf), points, DateRange(d("2026-09-01"), d("2026-12-11")))
        // R7-21: a holding's first value is money already had, so the PPF entered on 15 Nov counts from the start.
        assertEquals(r(80_000), v.start)            // 20k + 50k + the PPF's 10k opening value
        assertEquals(r(98_000), v.end)              // 36k + 52k + 10k
        assertEquals(r(18_000), v.change)
        assertEquals(r(10_000), v.putIn)            // the 10k SIP instalment only
        assertEquals(r(8_000), v.market)
        val ppfLine = v.lines.first { it.info.id == 3L }
        assertEquals(r(10_000), ppfLine.start)      // entered mid-period: its opening value, not growth
        assertEquals(Money.ZERO, ppfLine.change)
        assertEquals(listOf(2L, 1L, 3L), v.lines.map { it.info.id })
        assertEquals(r(6_000), v.lines.first { it.info.id == 1L }.gain)
    }

    @Test fun allocationIncludesCountedBalancesInCash() {
        val v = WealthView.of(listOf(sip, fd, ppf), points, DateRange(d("2026-12-01"), d("2026-12-11")), balances = r(2_000))
        assertEquals(listOf("Market", "Cash and deposits", "Retirement"), v.groups.map { it.group })
        assertEquals(r(54_000), v.groups[1].value)
        assertEquals(100, v.groups.sumOf { it.share })
        assertEquals(r(100_000), v.end)
        assertEquals(r(93_000), v.start)            // 31k + 50k + 10k on 30 Nov, plus 2k balances
    }

    @Test fun emergencyFundUsesReachableHoldingsAndBalances() {
        val v = WealthView.of(listOf(sip, fd), points, DateRange(d("2026-12-01"), d("2026-12-11")), balances = r(8_000), monthlyEssential = r(10_000), targetMonths = 6)
        assertEquals(r(60_000), v.emergency.reachable)
        assertEquals(r(60_000), v.emergency.target)
        assertTrue(v.emergency.covered)
        assertEquals("6.0", v.emergency.months.toString())
        val short = WealthView.of(listOf(sip, fd), points, DateRange(d("2026-12-01"), d("2026-12-11")), monthlyEssential = r(20_000))
        assertEquals(false, short.emergency.covered)
        assertEquals(52_000.0 / 120_000, short.emergency.fraction, 1e-9)
    }

    @Test fun averageSpendIsAPlainAverageOfFullMonths() {
        val today = d("2026-12-11")
        val m = mapOf(YearMonth.of(2026, 11) to r(30_000), YearMonth.of(2026, 10) to r(36_000), YearMonth.of(2026, 9) to r(24_000), YearMonth.of(2026, 12) to r(99_000))
        assertEquals(r(30_000), WealthView.averageMonthlySpend(m, today))
        assertEquals(r(30_000), WealthView.averageMonthlySpend(mapOf(YearMonth.of(2026, 11) to r(30_000)), today))
        assertEquals(Money.ZERO, WealthView.averageMonthlySpend(emptyMap(), today))
    }

    @Test fun growthSplitsMoneyPutInFromMarketAndRanksTypes() {
        val g = GrowthView.of(listOf(sip, fd, ppf), points, d("2026-08-31"), d("2026-12-11"))
        assertEquals(r(80_000), g.split.start)      // R7-21: the PPF's opening value is there from the start
        assertEquals(r(98_000), g.split.end)
        assertEquals(r(10_000), g.split.putIn)
        assertEquals(r(8_000), g.split.market)
        assertEquals(d("2026-12-11"), g.worth.last().first)
        assertEquals(r(98_000), g.worth.last().second)
        assertEquals(r(90_000), g.putInLine.last().second)
        assertEquals("Mutual fund or SIP", g.byType.first().first)
        assertEquals(20, g.byType.first().second)   // 6k growth on 20k start + 10k put in
    }
}
