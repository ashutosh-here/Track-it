package app.trackit.ui.screen

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.core.axio.AxioMapper
import app.trackit.core.axio.AxioReader
import app.trackit.core.axio.ImportPlan
import app.trackit.core.axio.NotAnAxioExport
import app.trackit.data.Repo
import app.trackit.data.Settings
import app.trackit.data.ownMoneyRules
import app.trackit.data.saveOwnerName
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.Divider
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.CapsLabel
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.theme.colorOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.trackit.ui.component.LinkButton
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun WelcomeScreen(start: () -> Unit, restore: () -> Unit) {
    ScreenFrame(bottom = { BottomActions { PrimaryButton("Get started", start); LinkButton("Restore from a backup", restore) } }) {
        Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Ink.wealth), contentAlignment = Alignment.Center) {
                Icon(TrackitIcons.Logo, null, tint = Ink.onWealth, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Track-it", style = T.titleS, color = Ink.text)
        }
        Text("Your spending and your wealth, in one place.", style = T.display.copy(fontSize = T.display.fontSize * 1.05f), color = Ink.text, modifier = Modifier.padding(top = 20.dp))
        Text("Track every rupee you spend and watch what you own grow, without juggling two apps.", style = T.body.copy(fontSize = T.bodyM.fontSize * 1.08f), color = Ink.textSecondary)
        Spacer(Modifier.height(12.dp))
        Promise(TrackitIcons.Phone, "Stays on this phone", "No account, no servers, no ads.")
        Promise(TrackitIcons.Message, "Reads only bank SMS", "Messages from banks and cards, nothing else.")
        Promise(TrackitIcons.Lock, "Encrypted nightly backup", "To your own Google Drive, locked with your passphrase.")
    }
}

@Composable
private fun Promise(icon: ImageVector, title: String, text: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Ink.surface), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Ink.textSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = T.bodyM, color = Ink.text)
            Text(text, style = T.label, color = Ink.textMuted)
        }
    }
}

// ---------------- Axio import (ON-3, IM-*) ----------------

data class ImportState(
    val fileName: String? = null,
    val fileSize: Long = 0,
    val plan: ImportPlan? = null,
    val reading: Boolean = false,
    val importing: Boolean = false,
    val error: String? = null,
    val result: Repo.ImportResult? = null,
    /** Mapping choices (R2-11): new category name → merge into an existing one, or keep. */
    val merge: Map<String, Long> = emptyMap(),
    val existing: List<app.trackit.data.CategoryEntity> = emptyList(),
    /** Unknown accounts kept as wallets (R2-4); the rest are left off their rows. */
    val keep: Set<String> = emptySet(),
    /** Masked digits that fit more than one account: label → the accounts that fit, and the answer. */
    val ask: Map<String, List<app.trackit.data.AccountEntity>> = emptyMap(),
    val answers: Map<String, Long> = emptyMap(),
)

class ImportVm(private val repo: Repo) : ViewModel() {
    val state = MutableStateFlow(ImportState())

    fun merge(name: String, into: Long?) = state.update { it.copy(merge = if (into == null) it.merge - name else it.merge + (name to into)) }
    fun keep(label: String, on: Boolean) = state.update { it.copy(keep = if (on) it.keep + label else it.keep - label) }
    fun answer(label: String, id: Long) = state.update { it.copy(answers = it.answers + (label to id)) }

    fun read(name: String?, size: Long, text: () -> String) {
        state.value = ImportState(name, size, reading = true)
        viewModelScope.launch {
            try {
                val plan = withContext(Dispatchers.IO) {
                    val file = AxioReader.read(text())
                    val existing = repo.existingCategoryNames()
                    val learned = HashMap<String, String?>()
                    for (r in file.rows) if (r.place !in learned) learned[r.place] = repo.learnedCategoryName(r.place)
                    // The export's "Name" line is the owner as banks show them: kept, so their own money is not income (R4-1).
                    if (file.owner != null && repo.setting(Settings.OWNER_NAME) == null) repo.saveOwnerName(file.owner)
                    val (owner, vpas) = repo.ownMoneyRules()
                    AxioMapper.plan(file, existing, owner ?: file.owner, vpas) { learned[it] }
                }
                val (ask, cats) = withContext(Dispatchers.IO) {
                    val matches = repo.accountMatches(plan)
                    val accs = repo.db.accounts().all().associateBy { it.id }
                    val ask = matches.mapNotNull { (label, m) -> (m as? app.trackit.core.accounts.AccountMatch.Ask)?.let { a -> label to a.ids.mapNotNull { accs[it] } } }.toMap()
                    ask to repo.categories().filter { !it.archived }
                }
                state.update { it.copy(plan = plan, reading = false, existing = cats, ask = ask) }
            } catch (e: NotAnAxioExport) {
                state.update { it.copy(reading = false, error = e.message) }
            } catch (e: Exception) {
                state.update { it.copy(reading = false, error = "Could not read this file: ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }

    fun import() {
        val plan = state.value.plan ?: return
        state.update { it.copy(importing = true) }
        viewModelScope.launch {
            val st = state.value
            val opts = Repo.ImportOptions(
                categories = st.merge.mapValues { (name, id) ->
                    val look = app.trackit.core.categorise.CategoryLooks.guess(name)
                    Repo.CategoryChoice(id.takeIf { it > 0 }, look.icon, look.color)
                },
                keepAccounts = st.keep,
                accountFor = st.answers,
            )
            val r = withContext(Dispatchers.IO) { repo.importAxio(plan, opts) }
            state.update { it.copy(importing = false, result = r) }
        }
    }
}

private fun Uri.nameAndSize(ctx: android.content.Context): Pair<String?, Long> =
    ctx.contentResolver.query(this, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) to (if (c.isNull(1)) 0L else c.getLong(1)) else null to 0L
    } ?: (null to 0L)

@Composable
fun ImportRoute(vm: ImportVm, onboarding: Boolean, back: () -> Unit, next: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (name, size) = uri.nameAndSize(ctx)
            vm.read(name, size) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
        }
    }
    ImportScreen(s, onboarding, back, { pick.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }, vm::import, next, vm::merge, vm::keep, vm::answer)
}

@Composable
fun ImportScreen(
    s: ImportState, onboarding: Boolean, back: () -> Unit, pick: () -> Unit, import: () -> Unit, next: () -> Unit,
    merge: (String, Long?) -> Unit = { _, _ -> }, keep: (String, Boolean) -> Unit = { _, _ -> }, answer: (String, Long) -> Unit = { _, _ -> },
) {
    var mergeFor by remember { mutableStateOf<String?>(null) }
    var askFor by remember { mutableStateOf<String?>(null) }
    val p = s.plan
    val fmt = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
    ScreenFrame(
        top = { if (onboarding) StepHeader(2, back) else TopBar("Import from Axio", back) },
        bottom = {
            BottomActions {
                when {
                    s.result != null -> PrimaryButton(if (onboarding) "Continue" else "Done", next)
                    p != null -> PrimaryButton(if (s.importing) "Importing…" else "Import ${indian(p.preview.total)} transactions", import, enabled = !s.importing && p.preview.total > 0)
                    else -> PrimaryButton("Pick the CSV file", pick)
                }
                if (onboarding && s.result == null) LinkButton("Skip for now", next)
            }
        },
    ) {
        if (onboarding) Text("Bring your history from Axio", style = T.title, color = Ink.text)
        Text("Pick the CSV you exported from Axio. Categories, tags and notes come across too.", style = T.body, color = Ink.textSecondary)
        if (s.fileName != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, Ink.outline, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Ink.surfaceRaised), contentAlignment = Alignment.Center) {
                    Icon(TrackitIcons.File, null, tint = Ink.textSecondary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.fileName, style = T.bodyM, color = Ink.text, maxLines = 1)
                    if (s.fileSize > 0) Text("${(s.fileSize + 1023) / 1024} KB", style = T.small, color = Ink.textMuted)
                }
                if (s.result == null && !s.importing) Text("Change", style = T.bodyM, color = Ink.wealth, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = pick).padding(8.dp))
            }
        }
        if (s.reading) Text("Reading…", style = T.body, color = Ink.textMuted)
        s.error?.let { Text(it, style = T.body, color = Ink.warning) }
        if (p != null && s.result == null) {
            InkCard {
                Text(indian(p.preview.total), style = T.hero, color = Ink.text)
                val range = if (p.preview.first != null && p.preview.last != null) ", ${fmt.format(p.preview.first)} to ${fmt.format(p.preview.last)}" else ""
                Text("transactions$range", style = T.label, color = Ink.textSecondary)
                Divider()
                Count("Expenses", p.preview.expenses)
                Count("Income", p.preview.income)
                Count("Transfers between your accounts", p.preview.transfers)
                if (p.preview.refunds > 0) Count("Refunds", p.preview.refunds)
                if (p.preview.cardBills > 0) Count("Card bills, not counted as spending", p.preview.cardBills)
                if (p.preview.joinedTransfers > 0) Count("Debit and credit pairs joined into one transfer", p.preview.joinedTransfers)
                Count("Tags brought across", p.preview.tags.size)
                if (p.preview.skipped > 0) Text("${p.preview.skipped} rows could not be read and will be skipped.", style = T.label, color = Ink.textMuted)
            }
            if (p.preview.newCategories.isNotEmpty()) {
                CapsLabel("Categories from the file")
                InkCard {
                    Text("Merge each into one of yours, or keep it as a new category.", style = T.label, color = Ink.textSecondary)
                    for (name in p.preview.newCategories) {
                        val look = app.trackit.core.categorise.CategoryLooks.guess(name)
                        val into = s.merge[name]?.let { id -> s.existing.firstOrNull { it.id == id } }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Choose where $name goes") { mergeFor = name }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            app.trackit.ui.component.CategoryIcon(into?.icon?.ifBlank { null } ?: look.icon, into?.let { colorOf(it.color) } ?: colorOf(look.color), 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = T.bodyM, color = Ink.text)
                                Text(if (into != null) "Goes into ${into.name}" else "New category", style = T.small, color = Ink.textMuted)
                            }
                            Text("Change", style = T.labelM, color = Ink.wealth)
                        }
                    }
                }
            }
            val unknown = p.accounts.filter { !it.known }
            if (unknown.isNotEmpty()) {
                CapsLabel("Not a bank account")
                InkCard {
                    Text("These are not from a bank, so their rows come in without an account unless you keep them as a wallet.", style = T.label, color = Ink.textSecondary)
                    for (a in unknown) ToggleRow(a.label, "Keep as a wallet", a.label in s.keep, { keep(a.label, it) })
                }
            }
            if (s.ask.isNotEmpty()) {
                CapsLabel("Which account is this?")
                InkCard {
                    for ((label, fits) in s.ask) {
                        val chosen = s.answers[label]?.let { id -> fits.firstOrNull { it.id == id } }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { askFor = label }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(label, style = T.bodyM, color = Ink.text)
                                Text(chosen?.let { "Goes to ${Lookups.accountName(it)}" } ?: "${fits.size} of your accounts end in these digits", style = T.small, color = Ink.textMuted)
                            }
                            Text("Choose", style = T.labelM, color = Ink.wealth)
                        }
                    }
                }
            }
        }
        s.result?.let { r ->
            InkCard {
                Text("Imported ${indian(r.added)} transactions", style = T.titleS, color = Ink.text)
                if (r.duplicates > 0) Text("${indian(r.duplicates)} were already here and were skipped.", style = T.label, color = Ink.textSecondary)
                Text(
                    listOf(
                        count(r.newCategories, "new category", "new categories"),
                        count(r.newTags, "new tag", "new tags"),
                        count(r.newAccounts, "new account", "new accounts"),
                    ).joinToString(", ") + ".",
                    style = T.label, color = Ink.textSecondary,
                )
            }
        }
    }
    ImportPickers(s, mergeFor, askFor, merge, answer) { mergeFor = null; askFor = null }
}

@Composable
private fun ImportPickers(s: ImportState, mergeFor: String?, askFor: String?, merge: (String, Long?) -> Unit, answer: (String, Long) -> Unit, close: () -> Unit) {
    mergeFor?.let { name ->
        app.trackit.ui.component.PickerDialog("Where should $name go?", listOf<app.trackit.data.CategoryEntity?>(null) + s.existing, { it?.name?.let { n -> "Into $n" } ?: "Keep as a new category" }, { merge(name, it?.id); close() }, close)
    }
    askFor?.let { label ->
        app.trackit.ui.component.PickerDialog("Which account is $label?", s.ask[label].orEmpty(), { Lookups.accountName(it) }, { answer(label, it.id); close() }, close)
    }
}

@Composable
private fun Count(label: String, n: Int) {
    Row { Text(label, style = T.body, color = Ink.textSecondary, modifier = Modifier.weight(1f)); Text(indian(n), style = T.amount, color = Ink.text) }
}

fun indian(n: Int): String = app.trackit.core.format.Rupees.group(n.toLong())

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"
