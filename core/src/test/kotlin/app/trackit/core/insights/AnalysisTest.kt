package app.trackit.core.insights

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** R5-9 with sample figures only. */
class AnalysisTest {
    private fun s(at: String, rupees: Long, payee: String = "Sample shop", cat: Long? = 1) = SpendItem(LocalDateTime.parse(at), rupees * 100, payee, cat)

    @Test fun `weekend days cost more per day`() {
        // 7 to 13 Dec 2026: Mon to Sun
        val items = listOf(s("2026-12-07T10:00", 100), s("2026-12-08T10:00", 100), s("2026-12-12T20:00", 900, cat = 2), s("2026-12-13T13:00", 300, cat = 2))
        val stats = Analysis.byWeekday(items, LocalDate.parse("2026-12-07"), LocalDate.parse("2026-12-13"))
        assertEquals(90_000, stats.first { it.day == DayOfWeek.SATURDAY }.total)
        assertEquals(2L, stats.first { it.day == DayOfWeek.SATURDAY }.topCategory)
        val w = Analysis.weekSplit(stats)
        assertEquals(4_000, w.weekdayPerDay)      // ₹200 over 5 weekdays
        assertEquals(60_000, w.weekendPerDay)     // ₹1,200 over 2 weekend days
        assertEquals(1400, w.weekendMorePct)
    }

    @Test fun `time of day leaves out items with no time`() {
        val items = listOf(s("2026-12-07T08:30", 100, "Cafe"), s("2026-12-07T13:00", 300, "Lunch"), s("2026-12-07T19:00", 600, "Dinner"), s("2026-12-07T00:00", 5000, "Import"))
        val parts = Analysis.byDayPart(items)
        assertEquals(60, parts.first { it.part == Analysis.DayPart.EVENING }.sharePct)
        assertEquals("Dinner", parts.first { it.part == Analysis.DayPart.EVENING }.topPayees.first().first)
        assertEquals(0, parts.first { it.part == Analysis.DayPart.NIGHT }.total)
        assertEquals(1, Analysis.untimed(items))
    }

    @Test fun `category this month against its usual uses the pace of a month under way`() {
        val items = listOf(
            s("2026-09-05T10:00", 3000), s("2026-10-05T10:00", 3000), s("2026-11-05T10:00", 3000),
            s("2026-12-05T10:00", 1500), // by 15 Dec: pace ₹3,100 for 31 days
            s("2026-11-10T10:00", 800, cat = 2),
        )
        val t = Analysis.trends(items, YearMonth.of(2026, 12), dayOfMonth = 15)
        val food = t.first { it.categoryId == 1L }
        assertEquals(150_000, food.now)
        assertEquals(300_000, food.usual)
        assertEquals(3, food.changePct)
        val other = t.first { it.categoryId == 2L }
        assertEquals(0, other.now); assertTrue(other.usual > 0)
    }

    @Test fun `categories on the same day`() {
        val items = (1..5).flatMap { d -> listOf(s("2026-12-0${d}T20:00", 500, cat = 3), s("2026-12-0${d}T23:00", 200, cat = 4)) } +
            listOf(s("2026-12-09T10:00", 100, cat = 5), s("2026-12-09T11:00", 100, cat = 3))
        val tg = Analysis.together(items)
        assertEquals(Analysis.Together(3, 4, 5, 5), tg.first())
        assertTrue(tg.none { it.a == 3L && it.b == 5L })
    }

    @Test fun `budget pace`() {
        val items = listOf(s("2026-12-02T10:00", 10_000), s("2026-12-10T10:00", 6_000))
        val p = Analysis.pace(items, YearMonth.of(2026, 12), LocalDate.parse("2026-12-10"), 35_000 * 100)
        assertEquals(1_600_000, p.spent)
        assertEquals(1_129_032, p.expectedByNow)
        assertTrue(p.ahead)
        assertEquals(4_960_000, p.projected)
        assertEquals(86_364, p.perDayLeft) // ₹19,000 over 22 days
    }
}
