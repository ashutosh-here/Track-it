package app.trackit.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.trackit.core.period.Period
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** The period chips shared by Spends, the breakdown, Wealth and the PDF export, with the range line under them. */
@Composable
fun PeriodChips(period: Period, today: LocalDate, onPick: (Period) -> Unit, choices: List<Period> = Period.choices, showRange: Boolean = true) {
    var custom by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in choices) Chip(p.label(), p == period, { onPick(p) })
        Chip("Custom", period is Period.Custom, { custom = true }, leading = TrackitIcons.Calendar)
    }
    if (showRange) Text(period.range(today).label(), style = T.label, color = Ink.textMuted)
    if (custom) RangeDialog(period.range(today).from, period.range(today).to, today, { from, to -> Period.custom(from, to)?.let(onPick); custom = false }, { custom = false })
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RangeDialog(from: LocalDate, to: LocalDate, today: LocalDate, onDone: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    val st = rememberDateRangePickerState(initialSelectedStartDateMillis = from.utcMillis(), initialSelectedEndDateMillis = to.utcMillis())
    val colors = DatePickerDefaults.colors(
        containerColor = Ink.surfaceRaised, selectedDayContainerColor = Ink.wealth, selectedDayContentColor = Ink.onWealth,
        dayInSelectionRangeContainerColor = Ink.wealth.copy(alpha = 0.18f),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                val a = st.selectedStartDateMillis?.utcDate()
                val b = (st.selectedEndDateMillis ?: st.selectedStartDateMillis)?.utcDate()
                if (a != null && b != null) onDone(minOf(a, b), minOf(maxOf(a, b), today)) else onDismiss()
            }) { Text("Done", color = Ink.wealth) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel", color = Ink.textSecondary) } },
        colors = DatePickerDefaults.colors(containerColor = Ink.surfaceRaised),
    ) { DateRangePicker(st, colors = colors, title = { Text("  Pick the start and end", style = T.label, color = Ink.textSecondary) }) }
}

/** A period as a short string for a route argument: m, l3, l6, l12, y2026-10, c2026-10-01_2026-12-11. */
object PeriodCode {
    fun of(p: Period): String = when (p) {
        Period.ThisMonth -> "m"
        is Period.LastMonths -> "l${p.n}"
        is Period.Month -> "y${p.month}"
        is Period.Custom -> "c${p.from}_${p.to}"
    }

    fun parse(s: String?): Period = runCatching {
        when {
            s.isNullOrBlank() || s == "m" -> Period.ThisMonth
            s.startsWith("l") -> Period.LastMonths(s.drop(1).toInt())
            s.startsWith("y") -> Period.Month(java.time.YearMonth.parse(s.drop(1)))
            s.startsWith("c") -> s.drop(1).split("_").let { Period.custom(LocalDate.parse(it[0]), LocalDate.parse(it[1])) } ?: Period.ThisMonth
            else -> Period.ThisMonth
        }
    }.getOrDefault(Period.ThisMonth)
}
