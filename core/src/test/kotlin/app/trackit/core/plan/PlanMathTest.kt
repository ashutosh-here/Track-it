package app.trackit.core.plan

import app.trackit.core.model.Money
import java.time.LocalDate
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlanMathTest {
    private val dec = YearMonth.of(2026, 12)
    private fun r(n: Long) = Money.ofRupees(n)
    private fun item(day: Int, amt: Long, refund: Boolean = false, counts: Boolean = true, bill: Boolean = false, cat: Long? = 1) =
        SpendItem(LocalDate.of(2026, 12, day), r(amt), refund, counts, bill, cat)

    @Test fun daysLeftCountsToday() {
        assertEquals(31, PlanMath.daysLeft(LocalDate.of(2026, 12, 1)))
        assertEquals(21, PlanMath.daysLeft(LocalDate.of(2026, 12, 11)))
        assertEquals(1, PlanMath.daysLeft(LocalDate.of(2026, 12, 31)))
        assertEquals(29, PlanMath.daysLeft(LocalDate.of(2028, 2, 1)))
        assertEquals(28, PlanMath.daysLeft(LocalDate.of(2027, 2, 1)))
    }

    @Test fun flexibleSpendingIgnoresBillsTransfersOneOffsAndOtherMonths() {
        val items = listOf(
            item(2, 1000), item(3, 500, refund = true), item(4, 2000, counts = false),
            item(1, 9000, bill = true), SpendItem(LocalDate.of(2026, 11, 30), r(700), false, true, false, 1),
        )
        assertEquals(r(500), PlanMath.flexibleSpent(items, dec))
    }

    @Test fun freeToSpend() {
        val f = PlanMath.freeToSpend(r(28_000), r(11_000), r(6_000), LocalDate.of(2026, 12, 11))
        assertEquals(r(11_000), f.free)
        assertEquals(21, f.daysLeft)
        assertEquals(r(523), f.perDay)
        assertEquals(r(17_000), f.flexibleRoom)
    }

    @Test fun overCapGoesNegativeWithNoDailyAmount() {
        val f = PlanMath.freeToSpend(r(10_000), r(5_000), r(6_000), LocalDate.of(2026, 12, 20))
        assertEquals(r(-1_000), f.free)
        assertEquals(Money.ZERO, f.perDay)
        assertTrue(f.usedFraction > 1)
    }

    @Test fun planHistory() {
        val plans = listOf(
            MonthPlan(YearMonth.of(2026, 1), r(90_000), r(30_000), 50, 30, 20),
            MonthPlan(YearMonth.of(2026, 3), r(90_000), r(35_000), 50, 30, 20),
        )
        assertEquals(r(30_000), PlanMath.planFor(YearMonth.of(2026, 2), plans)!!.cap)
        assertEquals(r(35_000), PlanMath.planFor(YearMonth.of(2026, 3), plans)!!.cap)
        assertEquals(r(35_000), PlanMath.planFor(YearMonth.of(2026, 12), plans)!!.cap)
        assertEquals(null, PlanMath.planFor(YearMonth.of(2025, 12), plans))
    }

    @Test fun categoryProgress() {
        val spent = PlanMath.spentByCategory(listOf(item(2, 3000, cat = 7), item(3, 500, refund = true, cat = 7), item(4, 100, cat = 8)), dec)
        assertEquals(r(2_500), spent[7])
        assertEquals(0.5, PlanMath.progress(spent[7]!!, r(5_000)))
        assertTrue(PlanMath.progress(r(6_000), r(5_000)) > 1)
    }

    @Test fun splitAddsUpExactly() {
        val parts = PlanMath.split(Money(10_001), listOf(50, 29, 21))
        assertEquals(10_001, parts.sumOf { it.paise })
    }

    @Test fun reportWeeks() {
        assertEquals(0, PlanMath.weekOf(LocalDate.of(2026, 11, 7)))
        assertEquals(1, PlanMath.weekOf(LocalDate.of(2026, 11, 8)))
        assertEquals(4, PlanMath.weekOf(LocalDate.of(2026, 11, 30)))
        assertEquals(listOf("1–7", "8–14", "15–21", "22–28", "29–30"), PlanMath.weekLabels(YearMonth.of(2026, 11)))
        assertEquals(4, PlanMath.weekLabels(YearMonth.of(2027, 2)).size)
    }
}
