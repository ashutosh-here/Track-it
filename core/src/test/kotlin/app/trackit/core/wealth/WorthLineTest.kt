package app.trackit.core.wealth

import app.trackit.core.model.Money
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class WorthLineTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun r(n: Long) = Money(n * 100)

    @Test
    fun allTimeUsesEveryMonthAndEndsToday() {
        val snaps = listOf(d("2025-08-31") to r(100_000), d("2025-09-30") to r(120_000), d("2025-10-31") to r(150_000))
        val w = WorthLine.of(snaps, r(160_000), d("2025-11-12"), null, emptyList(), emptyList())
        assertEquals(4, w.worth.size)
        assertEquals(d("2025-08-31"), w.from)
        assertEquals(r(60_000), w.grew)
        assertEquals(r(60_000), w.putIn)
        assertEquals(Money.ZERO, w.market)
    }

    @Test
    fun marketGainIsSplitOutAndTheDashedLineLeavesItOut() {
        val snaps = listOf(d("2025-08-31") to r(100_000), d("2025-09-30") to r(130_000))
        val hold = listOf(d("2025-08-31") to r(50_000), d("2025-09-30") to r(60_000), d("2025-10-10") to r(65_000))
        val put = listOf(d("2025-08-31") to r(50_000), d("2025-09-30") to r(55_000), d("2025-10-10") to r(55_000))
        val w = WorthLine.of(snaps, r(140_000), d("2025-10-10"), null, hold, put)
        assertEquals(r(40_000), w.grew)
        assertEquals(r(10_000), w.market)
        assertEquals(r(30_000), w.putIn)
        assertEquals(r(130_000), w.base.last().second)
    }

    @Test
    fun aWindowStartsAtTheLastPointBeforeIt() {
        val snaps = listOf(d("2025-06-30") to r(80_000), d("2025-07-31") to r(90_000), d("2025-08-31") to r(100_000))
        val w = WorthLine.of(snaps, r(110_000), d("2025-09-15"), d("2025-08-15"), emptyList(), emptyList())
        assertEquals(d("2025-08-15") to r(90_000), w.worth.first())
        assertEquals(r(20_000), w.grew)
    }

    @Test
    fun noHistoryGivesNoLine() {
        val w = WorthLine.of(emptyList(), r(5_000), d("2025-09-15"), null, emptyList(), emptyList())
        assertEquals(0, w.worth.size)
        assertEquals(Money.ZERO, w.grew)
    }
}
