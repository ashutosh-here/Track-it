package app.trackit.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.trackit.ui.theme.AppIcons
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * One date, picked on a plain month grid (R3-15). Replaces the stock range picker whose header broke on
 * large fonts: here the heading is one line that shrinks, and the grid's cells keep a fixed square.
 */
@Composable
fun DatePick(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, title: String = "Pick a date", max: LocalDate? = null) {
    var picked by remember { mutableStateOf(initial) }
    var month by remember { mutableStateOf(YearMonth.from(initial)) }
    val today = LocalDate.now()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 20.dp).widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink.surface)
                .padding(horizontal = 20.dp, vertical = 18.dp).testTag("date_pick"),
        ) {
            Text(title, style = T.body, color = Ink.textSecondary)
            Spacer(Modifier.size(6.dp))
            FitText(Fmt.weekday(picked).replace(",", ", ").replace(",  ", ", ") + " " + picked.year, T.titleS.copy(fontSize = 26.sp, lineHeight = 31.sp), tag = "date_head")
            Spacer(Modifier.size(12.dp))
            Hairline()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn("back", "Previous month", { month = month.minusMonths(1) }, bg = Ink.surface)
                Text(
                    month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.year, style = T.bodyM, color = Ink.text,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1,
                )
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { month = month.plusMonths(1) }.semantics { contentDescription = "Next month" }, contentAlignment = Alignment.Center) {
                    Icon(AppIcons.get("chev"), null, tint = Ink.text, modifier = Modifier.size(20.dp))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                for (d in DayOfWeek.entries) Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), style = T.small, color = Ink.textMuted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
            val lead = month.atDay(1).dayOfWeek.value - 1
            val cells = List(lead) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
            for (week in cells.chunked(7)) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                for (d in week) Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    if (d != null) {
                        val on = d == picked
                        val off = max != null && d.isAfter(max)
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(if (on) Ink.wealth else Ink.surface)
                                .clickable(enabled = !off, role = Role.RadioButton) { picked = d }.semantics { selected = on },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                d.dayOfMonth.toString(), style = if (d == today || on) T.bodyM else T.body, maxLines = 1,
                                color = when { on -> Ink.onWealth; off -> Ink.textMuted.copy(alpha = 0.4f); d == today -> Ink.wealth; else -> Ink.text },
                            )
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.size(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextAction("Cancel", onDismiss)
                Spacer(Modifier.width(8.dp))
                SmallButton("OK", { onPick(picked) }, primary = true, modifier = Modifier.widthIn(min = 96.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePick(initial: LocalTime, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val st = rememberTimePickerState(initial.hour, initial.minute, is24Hour = false)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(24.dp)).background(Ink.surface).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Time", style = T.bodyM, color = Ink.text, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
            TimePicker(st, colors = TimePickerDefaults.colors(
                clockDialColor = Ink.surfaceRaised, selectorColor = Ink.wealth, timeSelectorSelectedContainerColor = Ink.wealthTint,
                timeSelectorSelectedContentColor = Ink.wealth, periodSelectorSelectedContainerColor = Ink.wealthTint, periodSelectorSelectedContentColor = Ink.wealth,
                timeSelectorUnselectedContainerColor = Ink.surfaceRaised, timeSelectorUnselectedContentColor = Ink.text,
            ))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextAction("Cancel", onDismiss)
                Spacer(Modifier.width(8.dp))
                SmallButton("OK", { onPick(LocalTime.of(st.hour, st.minute)) }, primary = true, modifier = Modifier.widthIn(min = 96.dp))
            }
        }
    }
}
