package app.trackit.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.trackit.core.recurring.SkipWindow
import app.trackit.data.Repo
import app.trackit.data.addSkip
import app.trackit.data.removeSkip
import app.trackit.data.skips
import app.trackit.ui.component.Caption
import app.trackit.ui.component.DatePick
import app.trackit.ui.component.Hairline
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val skipDay = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

fun skipText(w: SkipWindow): String = if (w.start == w.end) w.start.format(skipDay) else w.start.format(skipDay) + " to " + w.end.format(skipDay)

/**
 * R11-9a, R11-9d: the times a repeating item or a goal is paused. He picks a start and an end on a calendar; nothing
 * posts on a due date inside the window, and it carries on after. Each window shows here and can be removed.
 */
@Composable
fun SkipEditor(repo: Repo, key: String, today: LocalDate, what: String = "instalments", tagPrefix: String = "", caption: String = "Skip for a while") {
    val scope = rememberCoroutineScope()
    var list by remember(key) { mutableStateOf<List<SkipWindow>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(key, tick) { list = repo.skips(key) }
    var start by remember { mutableStateOf<LocalDate?>(null) }
    var pickStart by remember { mutableStateOf(false) }
    Caption(caption)
    RowsCard(Modifier.testTag(tagPrefix + "skip_card")) {
        Column {
            if (list.isEmpty()) Text("Nothing skipped. Pick a start and an end date to pause these $what.", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(vertical = 12.dp))
            for ((i, w) in list.withIndex()) {
                if (i > 0) Hairline()
                Box(Modifier.testTag(tagPrefix + "skip_row")) {
                    Row3(skipText(w), if (w.end.isBefore(today)) "Past" else if (today in w) "Skipping now" else "Coming up") {
                        Text(
                            "Remove", style = T.labelM, color = Ink.warning,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) {
                                scope.launch { repo.removeSkip(key, w); tick++ }
                            }.padding(8.dp).testTag(tagPrefix + "skip_remove"),
                        )
                    }
                }
            }
        }
    }
    SecondaryButton("Skip a time", { pickStart = true }, Modifier.testTag(tagPrefix + "skip_add"))
    if (pickStart) DatePick(today, { d -> start = d; pickStart = false }, { pickStart = false }, "Skip from")
    start?.let { s0 ->
        DatePick(s0.plusMonths(1).minusDays(1), { e ->
            start = null
            scope.launch { repo.addSkip(key, s0, if (e.isBefore(s0)) s0 else e); tick++ }
        }, { start = null }, "Skip until (included)")
    }
}
