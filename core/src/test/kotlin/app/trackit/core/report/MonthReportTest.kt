package app.trackit.core.report

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

class MonthReportTest {
    private fun r(n: Long) = Money.ofRupees(n)
    private fun i(day: Int, n: Long, t: TxnType, cat: Long? = null) = ReportItem(LocalDate.of(2026, 11, day), r(n), t, cat)
    private val nov = YearMonth.of(2026, 11)

    @Test fun sharesOfPayAndKept() {
        val items = listOf(
            i(1, 80_000, TxnType.INCOME), i(2, 12_000, TxnType.EXPENSE, 1), i(9, 4_000, TxnType.EXPENSE, 2),
            i(10, 1_000, TxnType.REFUND, 2), i(15, 25_000, TxnType.TRANSFER), i(20, 9_000, TxnType.CARD_PAYMENT),
            i(30, 3_000, TxnType.EXPENSE, 3), ReportItem(LocalDate.of(2026, 12, 1), r(500), TxnType.EXPENSE, 1),
        )
        val rep = MonthReport.of(nov, items, invested = r(40_000), cap = r(20_000))
        assertEquals(r(80_000), rep.income)
        assertEquals(r(18_000), rep.spent)                 // card bill and move left out, refund subtracted
        assertEquals(r(22_000), rep.leftOver)
        assertEquals(50, rep.investedPct)
        assertEquals(23, rep.spentPct)
        assertEquals(27, rep.leftPct)
        assertEquals(77, rep.keptPct)
        assertEquals(r(62_000), rep.kept)
        assertEquals(r(2_000), rep.underCap)
        assertEquals(listOf(r(12_000), r(3_000), Money.ZERO, Money.ZERO, r(3_000)), rep.weeks)
        assertEquals(listOf("1–7", "8–14", "15–21", "22–28", "29–30"), rep.weekLabels)
        assertEquals(listOf<Long?>(1, 2, 3), rep.topCategories.map { it.first })
        assertEquals(r(3_000), rep.topCategories[1].second)
    }

    @Test fun noIncomeFallsBackToThePlannedIncome() {
        val rep = MonthReport.of(nov, listOf(i(3, 6_000, TxnType.EXPENSE, 1)), Money.ZERO, cap = null, plannedIncome = r(60_000))
        assertEquals(r(60_000), rep.income)
        assertEquals(10, rep.spentPct)
        assertEquals(90, rep.keptPct)
        assertEquals(null, rep.underCap)
    }

    @Test fun overspendingLeavesNothingOverAndNoNegativeShares() {
        val rep = MonthReport.of(nov, listOf(i(1, 10_000, TxnType.INCOME), i(3, 15_000, TxnType.EXPENSE, 1)), Money.ZERO, r(12_000))
        assertEquals(Money.ZERO, rep.leftOver)
        assertEquals(r(-3_000), rep.underCap)
        assertEquals(0, rep.keptPct)
    }

    @Test fun investingMoreThanThePayLeftComesFromSavings() {
        val items = listOf(i(1, 1_00_600, TxnType.INCOME), i(3, 24_600, TxnType.EXPENSE, 1))
        val rep = MonthReport.of(nov, items, invested = r(1_00_000), cap = r(35_000))
        assertEquals(r(76_000), rep.kept)
        assertEquals(76, rep.keptPct)
        assertEquals(Money.ZERO, rep.leftOver)
        assertEquals(0, rep.leftPct)
        assertEquals(r(24_000), rep.fromSavings)
    }
}
