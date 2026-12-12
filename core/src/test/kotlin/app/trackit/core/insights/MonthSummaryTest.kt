package app.trackit.core.insights

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class MonthSummaryTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun r(n: Long) = Money(n * 100)

    @Test
    fun averageUsesFullMonthsAndRefundsCountBack() {
        val items = listOf(
            MoneyItem(d("2025-07-05"), r(30_000), TxnType.EXPENSE, "Rent"),
            MoneyItem(d("2025-08-05"), r(40_000), TxnType.EXPENSE, "Rent"),
            MoneyItem(d("2025-08-09"), r(4_000), TxnType.REFUND, "Shop"),
            MoneyItem(d("2025-09-03"), r(9_000), TxnType.EXPENSE, "Rent"),
            MoneyItem(d("2025-08-01"), r(1_000), TxnType.TRANSFER, "Me"),
            MoneyItem(d("2025-07-01"), r(50_000), TxnType.INCOME, "Pay"),
            MoneyItem(d("2025-08-01"), r(50_000), TxnType.INCOME, "Pay"),
        )
        val s = MonthSummary.of(items, d("2025-07-01"), d("2025-09-10"))
        assertEquals(3, s.bars.size)
        assertEquals(r(36_000), s.bars[1].second)
        assertEquals(r(33_000), s.average)
        assertEquals(34, s.savedPct)
    }

    @Test
    fun payeesGroupAndSortByTotal() {
        val items = listOf(
            MoneyItem(d("2025-09-01"), r(300), TxnType.EXPENSE, "Swiggy", 1),
            MoneyItem(d("2025-09-02"), r(500), TxnType.EXPENSE, "SWIGGY", 1),
            MoneyItem(d("2025-09-02"), r(600), TxnType.EXPENSE, "D-Mart", 2),
        )
        val s = MonthSummary.of(items, d("2025-09-01"), d("2025-09-10"))
        assertEquals(2, s.payees[0].count)
        assertEquals(r(800), s.payees[0].total)
        assertEquals(1L, s.payees[0].categoryId)
        assertEquals(null, s.savedPct)
    }
}
