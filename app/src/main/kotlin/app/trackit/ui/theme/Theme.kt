package app.trackit.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val scheme = darkColorScheme(
    primary = Ink.wealth,
    onPrimary = Ink.onWealth,
    secondary = Ink.spend,
    onSecondary = Ink.bg,
    error = Ink.warning,
    background = Ink.bg,
    onBackground = Ink.text,
    surface = Ink.surface,
    onSurface = Ink.text,
    surfaceVariant = Ink.surfaceRaised,
    onSurfaceVariant = Ink.textSecondary,
    surfaceContainer = Ink.surface,
    surfaceContainerHigh = Ink.surfaceRaised,
    surfaceContainerHighest = Ink.surfaceSelected,
    surfaceContainerLow = Ink.surface,
    outline = Ink.outline,
    outlineVariant = Ink.outline,
)

@Composable
fun TrackitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(
            bodyLarge = T.body, bodyMedium = T.label, bodySmall = T.small,
            labelLarge = T.button, labelMedium = T.labelM, labelSmall = T.small,
            titleLarge = T.titleS, titleMedium = T.bodyM, titleSmall = T.labelM,
            headlineSmall = T.titleS, headlineMedium = T.title, headlineLarge = T.display,
        ),
        content = content,
    )
}
