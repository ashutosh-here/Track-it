package app.trackit.core.round13

import app.trackit.core.format.Share
import app.trackit.core.goals.GoalUse
import app.trackit.core.goals.SpendPick
import app.trackit.core.model.Money
import app.trackit.core.wealth.GoalPart
import app.trackit.core.wealth.PlaceClaims
import app.trackit.core.wealth.Parts
import app.trackit.core.wealth.WealthMath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** Round 13 core checks. Sample amounts only. */
class Round13CoreTest {
    private fun r(n: Long) = Money.ofRupees(n)

    @Test
    fun `R13-1a a goal takes parts from several places`() {
        val bank = Parts.split(PlaceClaims(r(80_000), false, null, mapOf(1L to r(20_000))))
        val fund = Parts.split(PlaceClaims(r(1_50_000), false, null, mapOf(1L to r(30_000))))
        assertEquals(r(50_000), bank.goals[1L]!! + fund.goals[1L]!!)
    }

    @Test
    fun `R13-1b a part in rupees stays the same when the value moves`() {
        val p = GoalPart(1, null, r(40_000))
        assertEquals(r(40_000), p.of(r(1_00_000)))
        assertEquals(r(40_000), p.of(r(1_20_000)))
    }

    @Test
    fun `R13-1c a part as a percent follows the value`() {
        val p = GoalPart(1, 2500, Money.ZERO)
        assertEquals(r(25_000), p.of(r(1_00_000)))
        assertEquals(r(30_000), p.of(r(1_20_000)))
        assertEquals(Money.ZERO, p.of(Money(-500)))
        // A percent part plus later set-asides there.
        assertEquals(r(27_000), GoalPart(1, 2500, r(2_000)).of(r(1_00_000)))
    }

    @Test
    fun `R13-1d parts always add up to the value, across random changes`() {
        val rnd = Random(13)
        repeat(5_000) {
            var value = rnd.nextLong(-50_000, 5_00_00_000)
            val goals = HashMap<Long, Long>()
            val pcts = HashMap<Long, Int>()
            var eOn = rnd.nextBoolean()
            var cap: Long? = if (rnd.nextBoolean()) rnd.nextLong(0, 3_00_00_000) else null
            repeat(rnd.nextInt(1, 12)) {
                when (rnd.nextInt(6)) {
                    0 -> goals.merge(rnd.nextLong(1, 5), rnd.nextLong(0, 1_00_00_000), Long::plus) // set aside
                    1 -> pcts[rnd.nextLong(1, 5)] = rnd.nextInt(0, 10_001)                        // % part
                    2 -> value = rnd.nextLong(-50_000, 5_00_00_000)                                // value update
                    3 -> goals.remove(rnd.nextLong(1, 5)).also { pcts.remove(rnd.nextLong(1, 5)) } // used or deleted
                    4 -> { eOn = rnd.nextBoolean(); cap = if (rnd.nextBoolean()) rnd.nextLong(0, 3_00_00_000) else null }
                    else -> Unit                                                                  // a skipped instalment
                }
                val parts = (goals.keys + pcts.keys).associateWith { id -> GoalPart(id, pcts[id], Money(goals[id] ?: 0)).of(Money(value)) }
                val s = Parts.split(PlaceClaims(Money(value), eOn, cap?.let(::Money), parts))
                assertEquals(value, s.emergency.paise + s.goalTotal.paise + s.free.paise)
                assertTrue(s.emergency.paise >= 0 && s.goals.values.all { it.paise >= 0 })
                assertEquals(maxOf(0L, -s.free.paise), s.over.paise)
            }
        }
    }

    @Test
    fun `R13-1e a part that would pass the value is blocked, and the room says what is free`() {
        val c = PlaceClaims(r(1_00_000), true, r(30_000), mapOf(1L to r(50_000)))
        assertEquals(r(20_000), Parts.roomForGoal(c, 2))
        assertTrue(Parts.goalFits(c, 2, r(20_000)))
        assertFalse(Parts.goalFits(c, 2, r(20_001)))
        // A goal's own part does not count against itself.
        assertEquals(r(70_000), Parts.roomForGoal(c, 1))
    }

    @Test
    fun `R13-1f a fall in value shows as over, and nothing is cut`() {
        val claims = PlaceClaims(r(80_000), true, r(30_000), mapOf(1L to r(60_000)))
        val s = Parts.split(claims)
        assertEquals(r(10_000), s.over)
        assertEquals(r(30_000), s.emergency)
        assertEquals(r(60_000), s.goals[1L])
    }

    @Test
    fun `R13-1g one liquid fund holds emergency money and two goals`() {
        val s = Parts.split(PlaceClaims(r(1_50_000), true, r(50_000), mapOf(1L to r(60_000), 2L to r(40_000))))
        assertEquals(r(50_000), s.emergency)
        assertEquals(r(1_00_000), s.goalTotal)
        assertEquals(Money.ZERO, s.free)
        assertEquals(Money.ZERO, s.over)
    }

    @Test
    fun `R13-2a emergency set to all of it is what no goal holds`() {
        val s = Parts.split(PlaceClaims(r(1_50_000), true, null, mapOf(1L to r(1_00_000))))
        assertEquals(r(50_000), s.emergency)
        assertEquals(Money.ZERO, s.free)
        // Goals above the value: emergency is zero, never below.
        assertEquals(Money.ZERO, Parts.split(PlaceClaims(r(50_000), true, null, mapOf(1L to r(70_000)))).emergency)
    }

    @Test
    fun `R13-2b emergency numbers are unchanged where no goal shares the place`() {
        assertEquals(r(2_40_000), Parts.split(PlaceClaims(r(2_40_000), true, null)).emergency)
        assertEquals(r(1_00_000), Parts.split(PlaceClaims(r(2_40_000), true, r(1_00_000))).emergency)
        assertEquals(Money.ZERO, Parts.split(PlaceClaims(r(2_40_000), false, r(1_00_000))).emergency)
    }

    @Test
    fun `R13-2c an emergency amount plus goals cannot pass the value`() {
        val c = PlaceClaims(r(1_00_000), true, null, mapOf(1L to r(70_000)))
        assertTrue(Parts.emergencyFits(c, r(30_000)))
        assertFalse(Parts.emergencyFits(c, r(30_001)))
        assertTrue(Parts.emergencyFits(c, null))
    }

    @Test
    fun `R13-3d a set-aside grows the source's part and leaves the value as it was`() {
        val before = Parts.split(PlaceClaims(r(60_000), false, null, mapOf(1L to r(5_000))))
        val after = Parts.split(PlaceClaims(r(60_000), false, null, mapOf(1L to r(10_000))))
        assertEquals(before.value, after.value)
        assertEquals(r(5_000), after.goals[1L]!! - before.goals[1L]!!)
        assertEquals(r(5_000), before.free - after.free)
    }

    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    @Test
    fun `R13-4a spends from the last 30 days, closest to the goal first`() {
        val l = listOf(
            SpendPick(1, r(49_990), now - 2 * day, "Shop A"),
            SpendPick(2, r(54_990), now - 1 * day, "Shop B"),
            SpendPick(3, r(55_000), now - 31 * day, "Too old"),
            SpendPick(4, r(4_999), now - 3 * day, "Controller"),
            SpendPick(5, r(55_100), now - 4 * day, "Shop C"),
        )
        assertEquals(listOf(2L, 5L, 1L, 4L), GoalUse.candidates(l, r(55_000), now).map { it.id })
    }

    @Test
    fun `R13-4c a spend within about 20 percent asks, others do not`() {
        assertTrue(GoalUse.near(r(54_990), r(50_000)))
        assertTrue(GoalUse.near(r(40_000), r(50_000)))
        assertFalse(GoalUse.near(r(39_999), r(50_000)))
        assertFalse(GoalUse.near(r(60_001), r(50_000)))
        assertFalse(GoalUse.near(r(100), Money.ZERO))
    }

    @Test
    fun `R13-4g linked spends up to what was set aside stay out of the plan`() {
        val c = GoalUse.covers(r(50_000), listOf(SpendPick(1, r(45_000), now - day, "PS5"), SpendPick(2, r(4_000), now, "Game")))
        assertEquals(r(45_000), c[1L]); assertEquals(r(4_000), c[2L])
    }

    @Test
    fun `R13-4h spending less leaves the rest free`() {
        assertEquals(r(5_000), GoalUse.leftover(r(50_000), r(45_000)))
        assertEquals(Money.ZERO, GoalUse.extra(r(50_000), r(45_000)))
    }

    @Test
    fun `R13-4i spending more counts the difference as normal spending`() {
        val c = GoalUse.covers(r(50_000), listOf(SpendPick(1, r(45_000), now - day, "PS5"), SpendPick(2, r(9_000), now, "Games")))
        assertEquals(r(45_000), c[1L]); assertEquals(r(5_000), c[2L])
        assertEquals(r(4_000), GoalUse.extra(r(50_000), r(54_000)))
        assertEquals(Money.ZERO, GoalUse.leftover(r(50_000), r(54_000)))
    }

    @Test
    fun `R13-5a shares have one decimal`() {
        assertEquals("55.2%", Share.text(552, 1000))
        assertEquals("33.3%", Share.text(1, 3))
        assertEquals("100.0%", Share.text(5, 5))
        assertEquals("0.0%", Share.text(0, 5))
    }

    @Test
    fun `R13-5b a share above zero that rounds to nothing shows as below 0_1 percent`() {
        assertEquals("<0.1%", Share.text(4, 10_000))
        assertEquals("0.1%", Share.text(5, 10_000))
        assertEquals("0.4%", Share.text(40, 10_000))
    }

    @Test
    fun `R13-6b expected return only projects`() {
        assertEquals(r(1_10_000), WealthMath.project(r(1_00_000), 1000, 1))
        assertEquals(r(1_21_000), WealthMath.project(r(1_00_000), 1000, 2))
        assertEquals(r(1_00_000), WealthMath.project(r(1_00_000), 1000, 0))
        assertNull(WealthMath.project(r(1_00_000), null, 5))
    }
}
