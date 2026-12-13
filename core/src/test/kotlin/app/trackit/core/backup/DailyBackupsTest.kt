package app.trackit.core.backup

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DailyBackupsTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun `files are filed by year and month`() {
        assertEquals("Track-it/backups/2026/03/track-it-2026-03-07.zip", DailyBackups.path(d("2026-03-07")))
        assertEquals(d("2026-03-07"), DailyBackups.dayOf("Track-it/backups/2026/03/track-it-2026-03-07.zip"))
        assertEquals(null, DailyBackups.dayOf("notes.txt"))
    }

    @Test fun `keeps thirty days and the last of each older month`() {
        val today = d("2026-12-13")
        val days = generateSequence(d("2026-09-01")) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        val gone = DailyBackups.toDelete(days, today).toSet()
        val kept = days.filter { it !in gone }
        assertTrue(kept.containsAll(days.takeLast(30)))
        assertTrue(d("2026-09-30") in kept && d("2026-10-31") in kept)
        assertTrue(d("2026-09-15") in gone && d("2026-11-01") in gone)
        assertTrue(d("2026-11-13") in gone)
        assertEquals(32, kept.size)
    }

    @Test fun `a missed night is caught up`() {
        val at = LocalTime.of(2, 0)
        assertTrue(DailyBackups.missed(null, at, LocalDateTime.parse("2026-12-13T09:00")))
        assertTrue(DailyBackups.missed(LocalDateTime.parse("2026-12-12T02:01"), at, LocalDateTime.parse("2026-12-13T09:00")))
        assertFalse(DailyBackups.missed(LocalDateTime.parse("2026-12-13T02:01"), at, LocalDateTime.parse("2026-12-13T09:00")))
        assertFalse(DailyBackups.missed(LocalDateTime.parse("2026-12-12T02:01"), at, LocalDateTime.parse("2026-12-13T01:30")))
    }

    @Test fun `pin is exactly four digits`() {
        assertTrue(DailyBackups.validPin("0420")); assertFalse(DailyBackups.validPin("42a0")); assertFalse(DailyBackups.validPin("12345"))
    }
}
