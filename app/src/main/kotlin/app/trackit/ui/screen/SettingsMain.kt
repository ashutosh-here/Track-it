package app.trackit.ui.screen

import androidx.compose.foundation.layout.Column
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
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons

/** One row in a settings group. */
data class SettingsRow(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val value: String, val onClick: () -> Unit)

@Composable
fun SettingsGroup(title: String, rows: List<SettingsRow>) {
    CapsLabel(title, Modifier.padding(top = 6.dp))
    InkCard(padding = PaddingValues(0.dp)) {
        Column {
            rows.forEachIndexed { i, r ->
                if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                FieldRow(r.icon, r.label, r.value, r.onClick)
            }
        }
    }
}

@Composable
fun SettingsScreen(go: (String) -> Unit, back: () -> Unit, extra: @Composable () -> Unit = {}, safety: @Composable () -> Unit = {}) {
    ScreenFrame(top = { TopBar("Settings", back) }) {
        extra()
        SettingsGroup("Money", listOf(
            SettingsRow(TrackitIcons.Tag, "Categories", "Categories and tags") { go(Routes.CATEGORIES) },
            SettingsRow(TrackitIcons.Bank, "Accounts", "Accounts and cards") { go(Routes.ACCOUNTS) },
            SettingsRow(TrackitIcons.Bolt, "Smart", "Remembered categories") { go(Routes.LEARNED) },
            SettingsRow(TrackitIcons.Repeat, "Repeating", "Bills, SIPs and salary") { go(Routes.RECURRING) },
            SettingsRow(TrackitIcons.File, "Import", "From an Axio CSV") { go(Routes.IMPORT) },
        ))
        SettingsGroup("Bank SMS", listOf(
            SettingsRow(TrackitIcons.Message, "Banks and cards", "Which senders are read") { go(Routes.SMS_SENDERS) },
            SettingsRow(TrackitIcons.Check, "Review", "New transactions from SMS") { go(Routes.REVIEW) },
            SettingsRow(TrackitIcons.Transfer, "Income and transfers", "Salary, own accounts, card bills") { go(Routes.LINKS) },
            SettingsRow(TrackitIcons.Bolt, "Notifications", "One for each transaction") { go(Routes.NOTIFY) },
        ))
        safety()
        SettingsGroup("Your data", listOf(
            SettingsRow(TrackitIcons.Download, "Export", "As PDF or CSV") { go(Routes.EXPORT_PDF) },
        ))
        Text("Track-it ${app.trackit.BuildConfig.VERSION_NAME} · open source · no account, no servers.", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(16.dp))
    }
}
