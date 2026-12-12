package app.trackit.core.period

import app.trackit.core.model.Money
import app.trackit.core.model.TxnType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PeriodTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun rangesForEachChoice() {
        val t = d("2026-12-11")
        assertEquals(DateRange(d("2026-12-01"), t), Period.ThisMonth.range(t))
        assertEquals(DateRange(d("2026-10-01"), t), Period.LastMonths(3).range(t))
        assertEquals(DateRange(d("2026-07-01"), t), Period.LastMonths(6).range(t))
        assertEquals(DateRange(d("2026-01-01"), t), Period.LastMonths(12).range(t))
        assertEquals(DateRange(d("2025-11-01"), d("2026-01-01")), Period.LastMonths(3).range(d("2026-01-01")))
        assertEquals(DateRange(d("2028-01-01"), d("2028-03-31")), Period.LastMonths(3).range(d("2028-03-31")))
        assertEquals(DateRange(d("2028-02-01"), d("2028-02-29")), Period.ThisMonth.range(d("2028-02-29")))
    }

    @Test fun customRange() {
        assertEquals(DateRange(d("2026-05-05"), d("2026-05-05")), Period.custom(d("2026-05-05"), d("2026-05-05"))!!.range(d("2026-12-11")))
        assertNull(Period.custom(d("2026-05-06"), d("2026-05-05")))
        assertFailsWith<IllegalArgumentException> { DateRange(d("2026-05-06"), d("2026-05-05")) }
    }

    @Test fun labels() {
        assertEquals("1 Oct to 11 Dec 2026", DateRange(d("2026-10-01"), d("2026-12-11")).label())
        assertEquals("1 to 11 Dec 2026", DateRange(d("2026-12-01"), d("2026-12-11")).label())
        assertEquals("1 Dec 2025 to 11 Dec 2026", DateRange(d("2025-12-01"), d("2026-12-11")).label())
    }

    @Test fun breakdownAddsUpAndLeavesOutMoves() {
        val items = listOf(
            BreakItem(d("2026-10-03"), TxnType.EXPENSE, Money(10_000_00), 1, setOf(10), 100),
            BreakItem(d("2026-11-03"), TxnType.EXPENSE, Money(5_000_00), 2, setOf(10, 11), 100),
            BreakItem(d("2026-11-04"), TxnType.REFUND, Money(1_000_00), 2, emptySet(), 100),
            BreakItem(d("2026-12-01"), TxnType.INCOME, Money(96_000_00), 9),
            BreakItem(d("2026-12-02"), TxnType.TRANSFER, Money(12_000_00), null),
            BreakItem(d("2026-12-09"), TxnType.CARD_PAYMENT, Money(24_310_00), null),
            BreakItem(d("2026-09-30"), TxnType.EXPENSE, Money(99_000_00), 1),
        )
        val b = Breakdown.of(items, Period.LastMonths(3).range(d("2026-12-11")))
        assertEquals(Money(14_000_00), b.spent)
        assertEquals(Money(96_000_00), b.cameIn)
        assertEquals(Money(36_310_00), b.moved)
        assertEquals(listOf(YearMonth.of(2026, 10) to Money(10_000_00), YearMonth.of(2026, 11) to Money(4_000_00), YearMonth.of(2026, 12) to Money(0)), b.byMonth)
        assertEquals(b.spent.paise, b.byCategory.sumOf { it.amount.paise })
        assertEquals(1.0, b.byCategory.sumOf { it.share }, 1e-9)
        assertEquals(listOf(1L, 2L), b.byCategory.map { it.key })
        assertEquals(Money(4_000_00), b.byCategory[1].amount)
        assertEquals(Money(15_000_00), b.byTag.first { it.key == 10L }.amount)
        assertEquals(Money(4_666_66), b.perMonthAverage)
    }

    @Test fun lastMonthThisYearAndAllTime() {
        val today = java.time.LocalDate.of(2026, 12, 12)
        assertEquals(DateRange(java.time.LocalDate.of(2026, 11, 1), java.time.LocalDate.of(2026, 11, 30)), Period.LastMonth.range(today))
        assertEquals(DateRange(java.time.LocalDate.of(2026, 1, 1), today), Period.ThisYear.range(today))
        Period.earliest = java.time.LocalDate.of(2025, 8, 3)
        assertEquals(DateRange(java.time.LocalDate.of(2025, 8, 3), today), Period.AllTime.range(today))
        assertEquals(17, Period.AllTime.range(today).months.size)
        Period.earliest = null
        assertEquals("Last 3 months", Period.LastMonths(3).sheetLabel())
    }
}
