package app.trackit.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.Divider
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons

/** One row in a settings group: what it opens, and a short state such as "Off" or "2:00 AM" on the right. */
data class SettingsRow(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val value: String, val onClick: () -> Unit)

@Composable
private fun SettingsLine(r: SettingsRow) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = r.onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(r.icon, null, tint = Ink.textMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(r.label, style = T.body, color = Ink.text, modifier = Modifier.weight(1f))
        if (r.value.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(r.value, style = T.label, color = Ink.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
        }
        Spacer(Modifier.width(8.dp))
        Icon(TrackitIcons.ChevronRight, null, tint = Ink.textMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SettingsGroup(title: String, rows: List<SettingsRow>) {
    CapsLabel(title, Modifier.padding(top = 6.dp))
    InkCard(padding = PaddingValues(0.dp)) {
        Column {
            rows.forEachIndexed { i, r ->
                if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                SettingsLine(r)
            }
        }
    }
}

@Composable
fun SettingsScreen(go: (String) -> Unit, back: () -> Unit, extra: @Composable () -> Unit = {}, safety: @Composable () -> Unit = {}) {
    ScreenFrame(top = { TopBar("Settings", back) }) {
        extra()
        SettingsGroup("Money", listOf(
            SettingsRow(TrackitIcons.Tag, "Categories and tags", "") { go(Routes.CATEGORIES) },
            SettingsRow(TrackitIcons.Bank, "Accounts and cards", "") { go(Routes.ACCOUNTS) },
            SettingsRow(TrackitIcons.Bolt, "Remembered categories", "") { go(Routes.LEARNED) },
            SettingsRow(TrackitIcons.Repeat, "Repeating payments", "") { go(Routes.RECURRING) },
            SettingsRow(TrackitIcons.File, "Import from Axio", "") { go(Routes.IMPORT) },
        ))
        SettingsGroup("Bank SMS", listOf(
            SettingsRow(TrackitIcons.Message, "Banks and cards from SMS", "") { go(Routes.SMS_SENDERS) },
            SettingsRow(TrackitIcons.Check, "New from SMS to check", "") { go(Routes.REVIEW) },
            SettingsRow(TrackitIcons.Transfer, "Income, transfers and card bills", "") { go(Routes.LINKS) },
            SettingsRow(TrackitIcons.Bolt, "Notifications", "") { go(Routes.NOTIFY) },
        ))
        safety()
        SettingsGroup("Your data", listOf(
            SettingsRow(TrackitIcons.Download, "Export as PDF or CSV", "") { go(Routes.EXPORT_PDF) },
        ))
        Text("Track-it ${app.trackit.BuildConfig.VERSION_NAME} · open source · no account, no servers.", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(16.dp))
    }
}
