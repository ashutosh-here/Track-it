package app.trackit.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import app.trackit.ui.theme.AppIcons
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


/** The period chips shared by the breakdown, Wealth and the PDF export, with the range line under them. Custom opens the period sheet. */
@Composable
fun PeriodChips(period: Period, today: LocalDate, onPick: (Period) -> Unit, choices: List<Period> = Period.choices, showRange: Boolean = true) {
    var custom by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in choices) Chip(p.label(), p == period, { onPick(p) })
        Chip("Custom", period is Period.Custom, { custom = true }, leading = TrackitIcons.Calendar)
    }
    if (showRange) Text(period.range(today).label(), style = T.label, color = Ink.textMuted)
    if (custom) PeriodSheet("Pick dates", period, today, { onPick(it); custom = false }, { custom = false })
}

/**
 * The period sheet (R3-2, R3-17): a plain list with All time, and Custom with a start and an end row,
 * each opening a one-month date grid. No range picker, so no broken header.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodSheet(title: String, period: Period, today: LocalDate, onApply: (Period) -> Unit, onDismiss: () -> Unit) {
    var pick by remember { mutableStateOf(period) }
    val r0 = period.range(today)
    var from by remember { mutableStateOf(r0.from) }
    var to by remember { mutableStateOf(r0.to) }
    var dateFor by remember { mutableStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Ink.surface, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = T.titleS, color = Ink.text, modifier = Modifier.padding(bottom = 8.dp))
            for (p in Period.sheet + listOf(Period.Custom(from, to))) {
                val on = if (p is Period.Custom) pick is Period.Custom else pick == p
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.RadioButton) { pick = if (p is Period.Custom) Period.Custom(from, to) else p }
                        .semantics { selected = on },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(on, null, colors = RadioButtonDefaults.colors(selectedColor = Ink.wealth, unselectedColor = Ink.textSecondary))
                    Spacer(Modifier.width(12.dp))
                    Text(p.sheetLabel(), style = T.body.copy(fontSize = 17.sp), color = Ink.text, maxLines = 1)
                }
            }
            if (pick is Period.Custom) RowsCard(Modifier.padding(start = 36.dp, top = 4.dp)) {
                Row3(Fmt.longDate(from), "Start date", lead = { Icon(AppIcons.get("cal"), null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { dateFor = 1 }) { Chev() }
                Hairline()
                Row3(Fmt.longDate(to), "End date", lead = { Icon(AppIcons.get("cal"), null, tint = Ink.textSecondary, modifier = Modifier.size(22.dp)) }, onClick = { dateFor = 2 }) { Chev() }
            }
            val first = Period.earliest
            Text(
                if (first != null) "All time: from your first record, ${Fmt.month(java.time.YearMonth.from(first))}, to today." else "All time: from your first record to today.",
                style = T.small, color = Ink.textMuted, modifier = Modifier.padding(vertical = 10.dp),
            )
            ButtonPair("Clear", { onApply(Period.ThisMonth) }, "Apply", { onApply(if (pick is Period.Custom) Period.custom(minOf(from, to), maxOf(from, to)) ?: Period.ThisMonth else pick) })
        }
    }
    if (dateFor != 0) DatePick(if (dateFor == 1) from else to, { d ->
        if (dateFor == 1) { from = d; if (to.isBefore(d)) to = d } else { to = d; if (from.isAfter(d)) from = d }
        pick = Period.Custom(from, to); dateFor = 0
    }, { dateFor = 0 }, title = if (dateFor == 1) "Start date" else "End date", max = today)
}

/** A period as a short string for a route argument: m, l3, l6, l12, y2026-10, c2026-10-01_2026-12-11. */
object PeriodCode {
    fun of(p: Period): String = when (p) {
        Period.ThisMonth -> "m"
        is Period.LastMonths -> "l${p.n}"
        is Period.Month -> "y${p.month}"
        is Period.Custom -> "c${p.from}_${p.to}"
        Period.LastMonth -> "p"
        Period.ThisYear -> "t"
        Period.AllTime -> "a"
    }

    fun parse(s: String?): Period = runCatching {
        when {
            s.isNullOrBlank() || s == "m" -> Period.ThisMonth
            s == "p" -> Period.LastMonth
            s == "t" -> Period.ThisYear
            s == "a" -> Period.AllTime
            s.startsWith("l") -> Period.LastMonths(s.drop(1).toInt())
            s.startsWith("y") -> Period.Month(java.time.YearMonth.parse(s.drop(1)))
            s.startsWith("c") -> s.drop(1).split("_").let { Period.custom(LocalDate.parse(it[0]), LocalDate.parse(it[1])) } ?: Period.ThisMonth
            else -> Period.ThisMonth
        }
    }.getOrDefault(Period.ThisMonth)
}
