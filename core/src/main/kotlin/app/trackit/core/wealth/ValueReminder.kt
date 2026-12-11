package app.trackit.core.wealth

import java.time.LocalDate
import java.time.YearMonth

/** WL-4: once a month, from the 1st, a reminder to update what holdings are worth. */
object ValueReminder {
    /**
     * True when the reminder should go out today: it is on, there is something to update, it has not gone out this
     * month, and no holding's value was already updated this month (nothing to remind about then).
     */
    fun due(today: LocalDate, on: Boolean, holdings: Int, lastSent: YearMonth?, lastUpdate: LocalDate?): Boolean {
        val month = YearMonth.from(today)
        if (!on || holdings == 0) return false
        if (lastSent != null && lastSent >= month) return false
        if (lastUpdate != null && YearMonth.from(lastUpdate) == month) return false
        return true
    }
}
