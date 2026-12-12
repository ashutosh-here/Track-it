package app.trackit.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.trackit.core.recurring.Every
import app.trackit.core.recurring.Recurrence
import app.trackit.core.recurring.Schedule
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Chev
import app.trackit.ui.component.Chip
import app.trackit.ui.component.DatePick
import app.trackit.ui.component.TimePick
import app.trackit.ui.component.ChipFlow
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.Hairline
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.Segmented
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * How a transaction repeats (R3-13): daily, weekly, monthly, yearly or every N days, weeks or months, from a first
 * date at a time, until never, a date or N times. The same for expenses, income and transfers.
 */
data class RepeatSpec(
    val on: Boolean = false,
    val unit: Every = Every.MONTH,
    val step: Int = 1,
    val custom: Boolean = false,
    val start: LocalDate,
    val time: LocalTime = LocalTime.of(9, 0),
    /** 0 never, 1 on a date, 2 after N times. */
    val endMode: Int = 0,
    val endDate: LocalDate? = null,
    val count: Int? = null,
) {
    val everyMonths: Int get() = if (unit == Every.MONTH) step else 1
    val minutes: Int get() = time.hour * 60 + time.minute

    fun schedule() = Schedule(
        start = start, dayOfMonth = start.dayOfMonth, everyMonths = everyMonths,
        end = if (endMode == 1) endDate else null, maxCount = if (endMode == 2) count else null, unit = unit, step = step,
    )

    fun text(): String = RecurringText.describe(unit.name, step, everyMonths, start.dayOfMonth, start, minutes)

    /** The next three dates after the first one, for the preview line. */
    fun next(): List<LocalDate> = Recurrence.dueDates(schedule(), start.plusDays(1), start.plusYears(3)).take(3)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepeatSheet(spec: RepeatSpec, onChange: (RepeatSpec) -> Unit, onDone: () -> Unit) {
    var r by remember { mutableStateOf(spec.copy(on = true)) }
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    fun set(x: RepeatSpec) { r = x; onChange(x) }
    ModalBottomSheet(onDismissRequest = onDone, containerColor = Ink.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Repeat", style = T.titleS, color = Ink.text, modifier = Modifier.weight(1f))
                Switch(
                    r.on, { set(r.copy(on = it)) }, modifier = Modifier.testTag("repeat_switch"),
                    colors = SwitchDefaults.colors(checkedThumbColor = Ink.onWealth, checkedTrackColor = Ink.wealth, uncheckedThumbColor = Ink.textMuted, uncheckedTrackColor = Ink.surfaceRaised),
                )
            }
            Text("How often", style = T.body, color = Ink.textSecondary)
            ChipFlow {
                Chip("Daily", r.on && !r.custom && r.unit == Every.DAY && r.step == 1, { set(r.copy(on = true, custom = false, unit = Every.DAY, step = 1)) })
                Chip("Weekly", r.on && !r.custom && r.unit == Every.WEEK && r.step == 1, { set(r.copy(on = true, custom = false, unit = Every.WEEK, step = 1)) })
                Chip("Monthly", r.on && !r.custom && r.unit == Every.MONTH && r.step == 1, { set(r.copy(on = true, custom = false, unit = Every.MONTH, step = 1)) })
                Chip("Yearly", r.on && !r.custom && r.unit == Every.YEAR, { set(r.copy(on = true, custom = false, unit = Every.YEAR, step = 1)) })
                Chip("Custom", r.on && r.custom, { set(r.copy(on = true, custom = true, unit = if (r.unit == Every.YEAR) Every.MONTH else r.unit, step = maxOf(2, r.step))) })
            }
            if (r.custom) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Every", style = T.body, color = Ink.textSecondary)
                Spacer(Modifier.width(10.dp))
                var n by remember { mutableStateOf(r.step.toString()) }
                BasicTextField(
                    n, { v -> n = v.filter { it.isDigit() }.take(3); n.toIntOrNull()?.takeIf { it > 0 }?.let { set(r.copy(step = it)) } },
                    singleLine = true, textStyle = T.bodyM.copy(color = Ink.text, textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), cursorBrush = SolidColor(Ink.wealth),
                    modifier = Modifier.width(56.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Ink.outline, RoundedCornerShape(12.dp))
                        .padding(vertical = 13.dp).semantics { contentDescription = "Every how many" },
                )
                Spacer(Modifier.width(10.dp))
                val units = listOf(Every.DAY, Every.WEEK, Every.MONTH)
                Segmented(listOf("days", "weeks", "months"), units.indexOf(r.unit).coerceAtLeast(0), { set(r.copy(unit = units[it])) }, Modifier.weight(1f))
            }
            RowsCard(Modifier.background(Ink.surfaceRaised, RoundedCornerShape(18.dp))) {
                Row3(Fmt.weekday(r.start).replace(",", ", ").replace(",  ", ", ") + " " + r.start.year, "First date", lead = { Icon(AppIcons.get("calendar"), null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { pickStart = true }) { Chev() }
                Hairline()
                Row3(Fmt.time(LocalDateTime.of(r.start, r.time)), "Time", lead = { Icon(AppIcons.get("clock"), null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { pickTime = true }) { Chev() }
                Hairline()
                Row3(dayText(r), "Day", lead = { Icon(AppIcons.get("repeat"), null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { pickStart = true }) { Chev() }
            }
            Caption("Ends")
            Segmented(listOf("Never", "On a date", "After N times"), r.endMode, { m ->
                set(r.copy(endMode = m, endDate = if (m == 1) r.endDate ?: r.start.plusYears(1) else r.endDate, count = if (m == 2) r.count ?: 12 else r.count))
                if (m == 1) pickEnd = true
            })
            if (r.endMode == 1) Row3("Last date", r.endDate?.let { Fmt.date(it, LocalDate.now()) }, onClick = { pickEnd = true }) { Chev() }
            if (r.endMode == 2) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Stop after", style = T.body, color = Ink.textSecondary)
                Spacer(Modifier.width(10.dp))
                var n by remember { mutableStateOf((r.count ?: 12).toString()) }
                BasicTextField(
                    n, { v -> n = v.filter { it.isDigit() }.take(3); n.toIntOrNull()?.takeIf { it > 0 }?.let { set(r.copy(count = it)) } },
                    singleLine = true, textStyle = T.bodyM.copy(color = Ink.text, textAlign = TextAlign.Center),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), cursorBrush = SolidColor(Ink.wealth),
                    modifier = Modifier.width(64.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Ink.outline, RoundedCornerShape(12.dp)).padding(vertical = 13.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text("times", style = T.body, color = Ink.textSecondary)
            }
            val next = r.next()
            if (r.on && next.isNotEmpty()) Text("Next: " + next.joinToString(", ") { Fmt.short(it) } + ". Works the same for income and transfers.", style = T.body, color = Ink.textSecondary)
            PrimaryButton("Done", onDone)
        }
    }
    if (pickStart) DatePick(r.start, { set(r.copy(start = it)); pickStart = false }, { pickStart = false }, title = "First date")
    if (pickEnd) DatePick(r.endDate ?: r.start.plusYears(1), { set(r.copy(endDate = it)); pickEnd = false }, { pickEnd = false }, title = "Ends on")
    if (pickTime) TimePick(r.time, { set(r.copy(time = it)); pickTime = false }) { pickTime = false }
}

private fun dayText(r: RepeatSpec): String = when (r.unit) {
    Every.DAY -> if (r.step == 1) "Every day" else "Every ${r.step} days"
    Every.WEEK -> "On " + r.start.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + "s"
    Every.MONTH -> "On the ${ordinal(r.start.dayOfMonth)} of " + if (r.step == 1) "each month" else "every ${r.step} months"
    Every.YEAR -> "On ${r.start.dayOfMonth} " + r.start.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
}
