package app.trackit.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.trackit.AppContainer
import app.trackit.data.Settings
import app.trackit.ui.Biometric
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Divider
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

fun lockAfterText(m: Int) = when (m) { 0 -> "Immediately"; 1 -> "After 1 minute"; else -> "After $m minutes" }

/** The Security and Backup groups of Settings (SC-2, BK-6). */
@Composable
fun SafetyGroups(c: AppContainer, go: (String) -> Unit) {
    val s by remember { c.repo.observeSettings() }.collectAsStateWithLifecycle(emptyMap())
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var pickAfter by remember { mutableStateOf(false) }
    val on = s[Settings.LOCK_ENABLED] == "1"
    val after = s[Settings.LOCK_AFTER_MIN]?.toIntOrNull() ?: 1

    app.trackit.ui.component.Caption("Security")
    app.trackit.ui.component.RowsCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column {
            ToggleRow("App lock", "Fingerprint or screen lock to open Track-it", on, onChange = { want: Boolean ->
                val a = ctx as? FragmentActivity
                if (!want) scope.launch { c.repo.putSetting(Settings.LOCK_ENABLED, "0") }
                else if (a == null) problem = "App lock is not available here."
                else Biometric.prompt(a, "Turn on app lock", {
                    problem = null
                    c.lock.unlocked(System.currentTimeMillis())
                    scope.launch { c.repo.putSetting(Settings.LOCK_ENABLED, "1") }
                }, { problem = it })
            })
            if (on) {
                Divider()
                FieldRow(TrackitIcons.Clock, "Lock", lockAfterText(after), { pickAfter = true })
            }
        }
    }
    problem?.let { Text(it, style = T.label, color = Ink.warning) }

    if (pickAfter) PickerDialog("Lock Track-it", listOf(0, 1, 5, 15), ::lockAfterText, {
        pickAfter = false; scope.launch { c.repo.putSetting(Settings.LOCK_AFTER_MIN, it.toString()) }
    }, { pickAfter = false })
}

private object Fmt0 { fun date(d: LocalDate) = app.trackit.ui.component.Fmt.date(d, LocalDate.now()) }

/** The Backup row's line in Settings: when the last one ran, or that it is off. */
fun backupLine(c: AppContainer, s: Map<String, String>): String {
    val lastOk = s[Settings.BACKUP_LAST_OK]?.toLongOrNull()
    val time = timeText(s[Settings.BACKUP_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(2, 0))
    return when {
        !c.vault.hasBackupKey -> "Not set up yet"
        s[Settings.BACKUP_LAST_ERROR] != null && (s[Settings.BACKUP_FAILED_NIGHTS]?.toIntOrNull() ?: 0) > 0 -> "The last backup failed · tap to see why"
        s[Settings.BACKUP_ON] == "1" && lastOk != null -> {
            val d = Instant.ofEpochMilli(lastOk).atZone(ZoneId.systemDefault()).toLocalDate()
            "Every night at $time · last " + (if (d == LocalDate.now()) "today" else if (d == LocalDate.now().minusDays(1)) "last night" else Fmt0.date(d))
        }
        s[Settings.BACKUP_ON] == "1" -> "Every night at $time · encrypted"
        else -> "Off"
    }
}
