package app.trackit.ui.theme

import androidx.compose.ui.graphics.Color

/** Warm ink colour tokens (design/README.md). */
object Ink {
    val bg = Color(0xFF12100E)
    val bgNav = Color(0xFF151310)
    val surface = Color(0xFF1C1916)
    val surfaceRaised = Color(0xFF25211D)
    val surfaceSelected = Color(0xFF3A332C)
    val outline = Color(0xFF342E28)
    val outlineStrong = Color(0xFF4A4239)
    val text = Color(0xFFF3EDE3)
    val textSecondary = Color(0xFFBDB3A5)
    val textMuted = Color(0xFF998F82)
    val spend = Color(0xFFF2A93B)
    val wealth = Color(0xFF9ED6B0)
    val onWealth = Color(0xFF10291A)
    val wealthTint = Color(0x219ED6B0)
    val warning = Color(0xFFFF8A65)
    val cashBar = Color(0xFFC9BBA6)

    /** A soft background for a chip or avatar in [c]. */
    fun tint(c: Color, alpha: Float = 0.14f) = c.copy(alpha = alpha)
}

fun colorOf(argb: Long): Color = Color(argb)
