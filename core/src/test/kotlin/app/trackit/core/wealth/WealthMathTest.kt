package app.trackit.core.wealth

import app.trackit.core.model.Money
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate

class WealthMathTest {
    private fun r(n: Long) = Money.ofRupees(n)
    private fun d(s: String) = LocalDate.parse(s)

    private val points = listOf(
        ValuePoint(1, d("2026-01-01"), r(100_000), r(100_000)),
        ValuePoint(1, d("2026-06-01"), r(120_000)),
        ValuePoint(2, d("2026-03-01"), r(50_000), r(50_000)),
        ValuePoint(1, d("2026-09-01"), r(140_000), r(10_000)),
    )

    @Test fun `net worth uses each holding's latest value on the date (WL-1)`() {
        assertEquals(r(100_000), WealthMath.netWorthOn(points, d("2026-02-01")))
        assertEquals(r(170_000), WealthMath.netWorthOn(points, d("2026-07-01")))
        assertEquals(r(190_000), WealthMath.netWorthOn(points, d("2026-12-01")))
        assertEquals(r(185_000), WealthMath.netWorthOn(points, d("2026-12-01"), balances = r(5_000), loans = r(10_000)))
    }

    @Test fun `growth splits into money put in and market growth (WL-7)`() {
        val s = WealthMath.split(points, d("2026-02-01"), d("2026-12-01"))
        assertEquals(r(90_000), s.change)
        assertEquals(r(60_000), s.putIn)
        assertEquals(r(30_000), s.market)
    }

    @Test fun `emergency fund months (WL-6)`() {
        assertEquals(BigDecimal("6.4"), WealthMath.emergencyMonths(r(160_000), r(25_000)))
        assertNull(WealthMath.emergencyMonths(r(1), Money.ZERO))
    }

    @Test fun `fd maturity compounds quarterly (WL-8)`() {
        // ₹1,00,000 at 7% for one year, quarterly: 1,07,186
        val m = WealthMath.maturity(r(100_000), 700, d("2026-01-01"), d("2027-01-01"))
        assertEquals(107_186L, m.rupees)
    }

    @Test fun `series ends on the given date`() {
        val s = WealthMath.series(points, d("2026-01-15"), d("2026-04-10"))
        assertEquals(listOf(d("2026-01-31"), d("2026-02-28"), d("2026-03-31"), d("2026-04-10")), s.map { it.first })
        assertEquals(r(150_000), s.last().second)
    }
}
