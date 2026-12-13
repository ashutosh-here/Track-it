package app.trackit.core.backup

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/**
 * Round 5 backups (R5-4..R5-7): one zip a day, filed by year and month, so the whole folder can be zipped and carried
 * to another phone. Layout under the folder the user picks:
 *
 *     Track-it/backups/2026/12/track-it-2026-12-13.zip
 *
 * Keeps every day of the last [KEEP_DAYS] days, and before that the last backup of each month.
 */
object DailyBackups {
    const val ROOT = "Track-it"
    const val DIR = "backups"
    const val KEEP_DAYS = 30
    const val DATA_ENTRY = "track-it-data.json"
    const val MANIFEST_ENTRY = "manifest.json"
    const val PIN_LENGTH = 4

    private val name = Regex("""track-it-(\d{4}-\d{2}-\d{2})\.zip""")

    fun fileName(day: LocalDate) = "track-it-$day.zip"

    /** Folder names from the backups folder down to the file's month. */
    fun monthDirs(day: LocalDate): List<String> = listOf(day.year.toString(), "%02d".format(day.monthValue))

    /** The path inside the picked folder, for messages and the README. */
    fun path(day: LocalDate) = (listOf(ROOT, DIR) + monthDirs(day) + fileName(day)).joinToString("/")

    fun dayOf(fileName: String): LocalDate? = name.matchEntire(fileName.substringAfterLast('/'))?.groupValues?.get(1)
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun isBackupName(fileName: String) = dayOf(fileName) != null

    fun validPin(pin: String) = pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

    /** Of the given backup days, which to delete on [today]: older than [KEEP_DAYS] days and not the last of its month. */
    fun toDelete(days: List<LocalDate>, today: LocalDate): List<LocalDate> {
        val cutoff = today.minusDays(KEEP_DAYS.toLong() - 1)
        val old = days.filter { it.isBefore(cutoff) }
        val keepMonthly = days.groupBy { YearMonth.from(it) }.values.map { it.max() }.toSet()
        return old.filter { it !in keepMonthly }.sorted()
    }

    /**
     * R5-7: true when a daily backup should have run but has not: the chosen time has passed since the last good one.
     * Used at app start and when the phone comes back online, so a missed night catches up.
     */
    fun missed(lastOk: LocalDateTime?, at: LocalTime, now: LocalDateTime): Boolean {
        val due = now.toLocalDate().atTime(at).let { if (it.isAfter(now)) it.minusDays(1) else it }
        return lastOk == null || lastOk.isBefore(due)
    }
}
