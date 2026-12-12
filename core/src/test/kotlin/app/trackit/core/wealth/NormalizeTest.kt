package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** R3-31: a holding saved today with older values recorded afterwards; its invested amount sits at the start. */
class NormalizeTest {
    private val today = LocalDate.of(2026, 12, 12)
    private val pts = listOf(
        ValuePoint(1, today, Money(1_40_000_00), added = Money(1_00_000_00)),
        ValuePoint(1, today.minusMonths(14), Money(1_00_000_00)),
        ValuePoint(1, today.minusMonths(8), Money(1_10_000_00)),
        ValuePoint(1, today.minusMonths(4), Money(1_20_000_00)),
        ValuePoint(1, today.minusMonths(1), Money(1_30_000_00)),
    )
    private val info = listOf(HoldingInfo(id = 1, name = "Sample index fund", type = "Mutual fund or SIP", group = "Market", reachable = false, invested = Money(1_00_000_00)))

    private val snaps = pts.filter { it.date.isBefore(today) }.map { it.date to it.value }

    @Test fun marketOverWindows() {
        for ((months, want) in listOf(3L to 20_000_00L, 6L to 30_000_00L)) {
            val g = GrowthView.of(info, pts, today.minusMonths(months), today)
            val line = WorthLine.of(snaps, Money(1_40_000_00), today, today.minusMonths(months), g.worth, g.putInLine)
            assertEquals(Money(want), line.market, "last $months months")
        }
        val all = GrowthView.of(info, pts, today.minusMonths(20), today)
        assertEquals(Money(40_000_00), WorthLine.of(snaps, Money(1_40_000_00), today, null, all.worth, all.putInLine).market, "all time")
    }

    @Test fun firstPointKeepsItsOwnAddedAmount() {
        val p = listOf(ValuePoint(2, today.minusMonths(2), Money(50_000_00), Money(50_000_00)), ValuePoint(2, today, Money(70_000_00), Money(10_000_00)))
        assertEquals(p.sortedBy { it.date }, WealthMath.normalize(p))
    }
}
