package app.trackit.ui.screen

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.trackit.ui.component.Bar3
import app.trackit.ui.component.Caption
import app.trackit.ui.component.Chev
import app.trackit.ui.component.Row3
import app.trackit.ui.component.RowsCard
import app.trackit.ui.component.RowsOf
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.Tile
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T

/** One row in a settings group (design 23): a coloured square icon, its name, and one line on what it holds now. */
data class SettingsRow(val icon: String, val label: String, val sub: String, val color: Color = Ink.textSecondary, val onClick: () -> Unit)

object SetColors {
    val blue = Color(0xFF7FA7F5)
    val amber = Color(0xFFE9B45A)
    val green = Color(0xFF8FD3A8)
    val teal = Color(0xFF6FD3B8)
    val coral = Color(0xFFF08A6C)
    val purple = Color(0xFFB79CF2)
    val sky = Color(0xFF7CC4F0)
}

@Composable
fun SettingsGroup(title: String, rows: List<SettingsRow>) {
    Caption(title)
    RowsCard(Modifier.testTag("settings_" + title.lowercase().replace(' ', '_'))) {
        RowsOf(rows) { r -> Row3(r.label, r.sub.ifBlank { null }, lead = { Tile(r.icon, r.color) }, onClick = r.onClick, trailing = { Chev() }) }
    }
}

/** What the Settings list shows on each row, worked out by its route. */
data class SettingsFacts(val budget: String, val sms: String, val backup: String, val hide: String, val plan: String = "Take-home, spending and investing · tap to set")

@Composable
fun SettingsScreen(go: (String) -> Unit, back: () -> Unit, facts: SettingsFacts, onHide: () -> Unit, safety: @Composable () -> Unit = {}) {
    ScreenFrame(top = { Bar3("Settings", back) }) {
        SettingsGroup("Your money", listOf(
            // Round 4: the take-home pay and the spend and invest amounts from setup, editable any time.
            SettingsRow("wallet", "Monthly plan", facts.plan, SetColors.green) { go(Routes.SETUP_PLAN + "?edit=true") },
            SettingsRow("bank", "Accounts", "Banks, cards, cash · names, merge, delete", SetColors.blue) { go(Routes.ACCOUNTS) },
            SettingsRow("pie", "Categories and tags", "Spending and income categories, your tags", SetColors.amber) { go(Routes.CATEGORIES) },
            SettingsRow("sliders", "Budget", facts.budget, SetColors.green) { go(Routes.PLAN) },
            SettingsRow("repeat", "Repeating items", "Rent, subscriptions, SIPs, salary", SetColors.teal) { go(Routes.RECURRING) },
            SettingsRow("bolt", "Remembered categories", "Payees the app files for you", SetColors.amber) { go(Routes.LEARNED) },
        ))
        SettingsGroup("Bank SMS", listOf(
            SettingsRow("msg", "Bank SMS", facts.sms, SetColors.coral) { go(Routes.SMS_SENDERS) },
            SettingsRow("check", "New from SMS to check", "Confirm or change what came in", SetColors.coral) { go(Routes.REVIEW) },
            SettingsRow("swap", "Income, transfers and card bills", "How money moving between your accounts is read", SetColors.blue) { go(Routes.LINKS) },
            SettingsRow("info", "Notifications", "When the app tells you about a new spend", Ink.textSecondary) { go(Routes.NOTIFY) },
        ))
        SettingsGroup("Data", listOf(
            SettingsRow("upload", "Import from Axio", "Bring in your history from a CSV export", SetColors.purple) { go(Routes.IMPORT) },
            SettingsRow("cloud", "Backup to Google Drive", facts.backup, SetColors.sky) { go(Routes.BACKUP) },
            SettingsRow("clock", "Restore from a backup", "Bring back an encrypted backup", SetColors.sky) { go(Routes.RESTORE) },
            SettingsRow("doc", "Export as PDF or CSV", "A month's report or all your rows", Ink.textSecondary) { go(Routes.EXPORT_PDF) },
        ))
        safety()
        SettingsGroup("App", listOf(
            SettingsRow("eye", "Hide amounts", facts.hide, Ink.textSecondary, onHide),
        ))
        Text("Track-it ${app.trackit.BuildConfig.VERSION_NAME} · open source · no account, no servers.", style = T.small, color = Ink.textMuted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
    }
}
