package app.trackit.core.format

import java.util.Locale

/** R13-5: a share of a whole, always with one decimal ("55.2%"), and "<0.1%" for a part above zero that rounds to 0. */
object Share {
    fun pct(part: Long, total: Long): Double = if (total <= 0 || part <= 0) 0.0 else part * 100.0 / total

    fun text(part: Long, total: Long): String = text(pct(part, total))

    fun text(pct: Double): String = when {
        pct <= 0.0 -> "0.0%"
        pct < 0.05 -> "<0.1%"
        else -> String.format(Locale.ENGLISH, "%.1f%%", pct)
    }
}
