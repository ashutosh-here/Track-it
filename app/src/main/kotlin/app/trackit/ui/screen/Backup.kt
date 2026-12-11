package app.trackit.ui.screen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.trackit.AppContainer
import app.trackit.backup.BackupManager
import app.trackit.backup.BackupStatus
import app.trackit.backup.DriveAuth
import app.trackit.core.backup.BackupCrypto
import app.trackit.core.backup.RecoveryKey
import app.trackit.data.Settings
import app.trackit.ui.component.BottomActions
import app.trackit.ui.component.Divider
import app.trackit.ui.component.FieldRow
import app.trackit.ui.component.Fmt
import app.trackit.ui.component.InkCard
import app.trackit.ui.component.InkField
import app.trackit.ui.component.PickerDialog
import app.trackit.ui.component.PrimaryButton
import app.trackit.ui.component.ScreenFrame
import app.trackit.ui.component.SecondaryButton
import app.trackit.ui.component.ToggleRow
import app.trackit.ui.component.TopBar
import app.trackit.ui.theme.Ink
import app.trackit.ui.theme.T
import app.trackit.ui.theme.TrackitIcons
import app.trackit.work.BackupWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class BackupUi(
    val busy: String? = null,
    val message: String? = null,
    /** A recovery key to show once, right after it is made. */
    val recovery: String? = null,
    val setUp: Boolean = false,
)

data class BackupState(
    val ui: BackupUi = BackupUi(),
    val on: Boolean = false,
    val time: LocalTime = LocalTime.of(2, 0),
    val wifi: Boolean = true,
    val charging: Boolean = false,
    val dest: String? = null,
    val status: BackupStatus = BackupStatus(null, null, null, 0),
)

/** Screen 20, BK-1..BK-7. */
class BackupVm(private val c: AppContainer, private val m: BackupManager, private val appContext: Context) : ViewModel() {
    private val ui = MutableStateFlow(BackupUi(setUp = m.isSetUp))
    private val status = MutableStateFlow(BackupStatus(null, null, null, 0))

    val state: StateFlow<BackupState> = combine(ui, c.repo.observeSettings(), status) { u, s, st ->
        BackupState(
            u, s[Settings.BACKUP_ON] == "1", s[Settings.BACKUP_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(2, 0),
            s[Settings.BACKUP_WIFI] != "0", s[Settings.BACKUP_CHARGING] == "1", s[Settings.BACKUP_DEST], st,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupState())

    init { refresh() }

    private fun refresh() = viewModelScope.launch { status.value = m.status() }
    private fun say(text: String?) = ui.update { it.copy(message = text, busy = null) }

    private fun set(key: String, value: String?) = viewModelScope.launch {
        c.repo.putSetting(key, value)
        BackupWorker.schedule(appContext) // re-plan with the new choice
    }

    fun setUp(pass: String, again: String) {
        when {
            pass.length < BackupCrypto.MIN_PASSPHRASE -> return say("Use at least ${BackupCrypto.MIN_PASSPHRASE} characters.")
            pass != again -> return say("The two passphrases are not the same.")
        }
        ui.update { it.copy(busy = "Making your backup key…", message = null) }
        viewModelScope.launch {
            val r = m.setUp(pass)
            ui.update { it.copy(busy = null, recovery = r, setUp = true) }
        }
    }

    fun recoverySaved() {
        ui.update { it.copy(recovery = null) }
        viewModelScope.launch {
            c.repo.putSetting(Settings.BACKUP_ON, "1")
            if (c.repo.setting(Settings.BACKUP_TIME) == null) c.repo.putSetting(Settings.BACKUP_TIME, "02:00")
            BackupWorker.schedule(appContext)
        }
    }

    fun changePassphrase(pass: String, again: String, done: () -> Unit) {
        when {
            pass.length < BackupCrypto.MIN_PASSPHRASE -> return say("Use at least ${BackupCrypto.MIN_PASSPHRASE} characters.")
            pass != again -> return say("The two passphrases are not the same.")
        }
        ui.update { it.copy(busy = "Changing the passphrase…") }
        viewModelScope.launch { m.changePassphrase(pass); say("Passphrase changed. Older backups still open with the old one or your recovery key."); done() }
    }

    fun newRecovery() {
        ui.update { it.copy(busy = "Making a new recovery key…") }
        viewModelScope.launch { val r = m.newRecoveryKey(); ui.update { it.copy(busy = null, recovery = r) } }
    }

    fun nightly(on: Boolean) = set(Settings.BACKUP_ON, if (on) "1" else "0")
    fun time(t: LocalTime) = set(Settings.BACKUP_TIME, t.toString())
    fun wifi(on: Boolean) = set(Settings.BACKUP_WIFI, if (on) "1" else "0")
    fun charging(on: Boolean) = set(Settings.BACKUP_CHARGING, if (on) "1" else "0")

    fun folder(ctx: Context, uri: Uri) = viewModelScope.launch {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        c.repo.putSetting(Settings.BACKUP_FOLDER, uri.toString())
        c.repo.putSetting(Settings.BACKUP_DEST, "folder")
        BackupWorker.schedule(appContext)
        say("Backups will go to the folder you picked.")
    }

    /** Asks Google for Drive access; [needsUser] shows Google's own sign-in when it is needed. */
    fun drive(ctx: Context, needsUser: (IntentSenderRequest) -> Unit) {
        ui.update { it.copy(busy = "Connecting to Google Drive…", message = null) }
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { DriveAuth.authorize(ctx) } }
            o.onSuccess { r ->
                when (r) {
                    is DriveAuth.Outcome.Token -> driveReady()
                    is DriveAuth.Outcome.NeedsUser -> { ui.update { it.copy(busy = null) }; needsUser(IntentSenderRequest.Builder(r.intent.intentSender).build()) }
                }
            }.onFailure { say("Google Drive sign-in is not set up in this build yet, so backups can go to a folder on this phone for now.") }
        }
    }

    fun driveResult(ctx: Context, data: Intent?) {
        if (DriveAuth.fromIntent(ctx, data) != null) viewModelScope.launch { driveReady() } else say("Google Drive was not connected.")
    }

    private suspend fun driveReady() {
        c.repo.putSetting(Settings.BACKUP_DEST, "drive")
        BackupWorker.schedule(appContext)
        say("Backups will go to your Google Drive, in a Track-it backups folder.")
    }

    fun backUpNow() {
        ui.update { it.copy(busy = "Backing up…", message = null) }
        viewModelScope.launch {
            val r = m.runNow()
            say(r.fold({ "Backed up, ${Formatter.formatShortFileSize(appContext, it)}." }, { BackupManager.words(it) }))
            refresh()
        }
    }
}

@Composable
fun BackupRoute(vm: BackupVm, back: () -> Unit, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { vm.folder(ctx, it) } }
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) vm.driveResult(ctx, r.data) else vm.driveResult(ctx, null)
    }
    BackupScreen(s, vm, back, go, pickFolder = { folder.launch(null) }, pickDrive = { vm.drive(ctx) { google.launch(it) } })
}

private val clock12 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
fun timeText(t: LocalTime): String = t.format(clock12).replace("am", "AM").replace("pm", "PM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(s: BackupState, vm: BackupVm, back: () -> Unit, go: (String) -> Unit, pickFolder: () -> Unit, pickDrive: () -> Unit) {
    var dialog by remember { mutableStateOf("") }
    val u = s.ui
    if (!u.setUp) return SetUpBackup(u, vm, back, go)
    ScreenFrame(
        top = { TopBar("Backup", back) },
        bottom = {
            BottomActions {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Restore", { go(Routes.RESTORE) }, Modifier.weight(1f))
                    PrimaryButton(u.busy ?: "Back up now", vm::backUpNow, Modifier.weight(1f), enabled = u.busy == null && s.dest != null)
                }
            }
        },
    ) {
        StatusCard(s)
        u.message?.let { Text(it, style = T.label, color = Ink.textSecondary) }
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow("Back up every night", null, s.on, vm::nightly)
                Divider()
                FieldRow(TrackitIcons.Clock, "At", timeText(s.time), { dialog = "time" })
                Divider()
                FieldRow(TrackitIcons.Cloud, "Save to", when (s.dest) { "drive" -> "Google Drive"; "folder" -> "A folder on this phone"; else -> "Choose" }, { dialog = "dest" },
                    valueColor = if (s.dest == null) Ink.warning else Ink.text)
                Divider()
                ToggleRow("Only on Wi-Fi", null, s.wifi, vm::wifi)
                Divider()
                ToggleRow("Only while charging", null, s.charging, vm::charging)
            }
        }
        InkCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(TrackitIcons.Shield, null, tint = Ink.wealth, modifier = Modifier.size(20.dp))
                Text("Encrypted before it leaves", style = T.bodyM, color = Ink.text)
            }
            Text(
                "Your passphrase locks every backup. This phone keeps the key in its secure chip, so nightly backups need nothing from you. You type the passphrase only to restore on a new phone.",
                style = T.label, color = Ink.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Passphrase", { dialog = "pass" }, Modifier.weight(1f))
                SecondaryButton("Recovery key", { dialog = "recovery" }, Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(TrackitIcons.Warning, null, tint = Ink.spend, modifier = Modifier.size(18.dp))
            Text("Lose both the passphrase and the recovery key and the backup cannot be opened by anyone.", style = T.label, color = Ink.spend)
        }
    }
    u.recovery?.let { RecoveryDialog(it, vm::recoverySaved) }
    when (dialog) {
        "time" -> {
            val st = rememberTimePickerState(s.time.hour, s.time.minute, is24Hour = false)
            Dialog(onDismissRequest = { dialog = "" }) {
                Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Back up at", style = T.bar, color = Ink.text, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp))
                    TimePicker(st, colors = TimePickerDefaults.colors(
                        clockDialColor = Ink.surface, selectorColor = Ink.wealth, timeSelectorSelectedContainerColor = Ink.wealthTint,
                        timeSelectorSelectedContentColor = Ink.wealth, periodSelectorSelectedContainerColor = Ink.wealthTint, periodSelectorSelectedContentColor = Ink.wealth,
                    ))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ dialog = "" }) { Text("Cancel", color = Ink.textSecondary) }
                        TextButton({ vm.time(LocalTime.of(st.hour, st.minute)); dialog = "" }) { Text("Done", color = Ink.wealth) }
                    }
                }
            }
        }
        "dest" -> PickerDialog("Save backups to", listOf("drive", "folder"), { if (it == "drive") "Google Drive" else "A folder on this phone" }, {
            dialog = ""; if (it == "drive") pickDrive() else pickFolder()
        }, { dialog = "" })
        "pass" -> PassphraseDialog("New passphrase", "Future backups use it. Older ones still open with the old passphrase or your recovery key.", u, { p, a -> vm.changePassphrase(p, a) { dialog = "" } }, { dialog = "" })
        "recovery" -> app.trackit.ui.component.ConfirmDialog(
            "Make a new recovery key?", "Future backups use the new key. Your old key still opens older backups.", "Make new key",
            { dialog = ""; vm.newRecovery() }, { dialog = "" },
        )
    }
}

@Composable
private fun StatusCard(s: BackupState) {
    val st = s.status
    val dest = when (s.dest) { "drive" -> "your Google Drive"; "folder" -> "a folder on this phone"; else -> null }
    InkCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (st.error != null) Ink.surfaceRaised else Ink.wealthTint), contentAlignment = Alignment.Center) {
                Icon(if (st.error != null) TrackitIcons.Warning else TrackitIcons.Cloud, null, tint = if (st.error != null) Ink.warning else Ink.wealth, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                val title = when {
                    st.error != null && st.lastOk == null -> "Last backup did not finish"
                    st.lastOk == null -> "Not backed up yet"
                    else -> {
                        val d = Instant.ofEpochMilli(st.lastOk).atZone(ZoneId.systemDefault())
                        val today = java.time.LocalDate.now()
                        when (d.toLocalDate()) { today -> "Backed up today"; today.minusDays(1) -> "Backed up last night"; else -> "Backed up on ${Fmt.date(d.toLocalDate(), today)}" }
                    }
                }
                Text(title, style = T.bodyM, color = Ink.text)
                val sub = when {
                    st.error != null -> st.error
                    st.lastOk != null -> listOfNotNull(timeText(Instant.ofEpochMilli(st.lastOk).atZone(ZoneId.systemDefault()).toLocalTime()), st.size?.let { "%.1f MB".format(it / 1_000_000.0) }, dest).joinToString(" · ")
                    dest == null -> "Choose where backups go"
                    else -> "Next at ${timeText(s.time)} to $dest"
                }
                Text(sub, style = T.small, color = if (st.error != null) Ink.warning else Ink.textMuted)
            }
        }
    }
}

@Composable
private fun SetUpBackup(u: BackupUi, vm: BackupVm, back: () -> Unit, go: (String) -> Unit) {
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    ScreenFrame(
        top = { TopBar("Backup", back) },
        bottom = { BottomActions { PrimaryButton(u.busy ?: "Set passphrase", { vm.setUp(pass, again) }, enabled = u.busy == null && pass.isNotEmpty() && again.isNotEmpty()); app.trackit.ui.component.LinkButton("Restore a backup instead", { go(Routes.RESTORE) }) } },
    ) {
        Text("Encrypted nightly backups", style = T.title, color = Ink.text)
        Text(
            "Pick a passphrase of at least ${BackupCrypto.MIN_PASSPHRASE} characters. Every backup is locked with it on this phone before it leaves. A few words you will remember work well.",
            style = T.body, color = Ink.textSecondary,
        )
        InkField(pass, { pass = it }, "Passphrase", secret = true)
        InkField(again, { again = it }, "The same passphrase again", secret = true)
        u.message?.let { Text(it, style = T.label, color = Ink.warning) }
        Text("Next you get a recovery key. Keep it somewhere safe: it opens your backups if you forget the passphrase.", style = T.small, color = Ink.textMuted)
    }
    u.recovery?.let { RecoveryDialog(it, vm::recoverySaved) }
}

@Composable
private fun RecoveryDialog(key: String, saved: () -> Unit) {
    val ctx = LocalContext.current
    Dialog(onDismissRequest = {}) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Your recovery key", style = T.titleS, color = Ink.text)
            Text("Write it down or keep it in a password manager. It is shown only now. With it, your backups open even without the passphrase.", style = T.label, color = Ink.textSecondary)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.surface).padding(16.dp), contentAlignment = Alignment.Center) {
                Text(RecoveryKey.format(key), style = T.mono, color = Ink.text)
            }
            SecondaryButton("Copy", {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                val clip = android.content.ClipData.newPlainText("Track-it recovery key", RecoveryKey.format(key))
                if (android.os.Build.VERSION.SDK_INT >= 24) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                cm?.setPrimaryClip(clip)
            })
            PrimaryButton("I have saved it", saved)
        }
    }
}

@Composable
fun PassphraseDialog(title: String, text: String, u: BackupUi, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var pass by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = T.titleS, color = Ink.text)
            Text(text, style = T.label, color = Ink.textSecondary)
            InkField(pass, { pass = it }, "Passphrase", secret = true)
            InkField(again, { again = it }, "The same again", secret = true)
            u.message?.let { Text(it, style = T.label, color = Ink.warning) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Cancel", onDismiss, Modifier.weight(1f))
                PrimaryButton(u.busy ?: "Save", { onSave(pass, again) }, Modifier.weight(1f), enabled = u.busy == null)
            }
        }
    }
}

data class RestoreState(
    val source: String? = null,          // "drive" or "file"
    val files: List<app.trackit.backup.StoredBackup> = emptyList(),
    val picked: app.trackit.backup.StoredBackup? = null,
    val bytes: ByteArray? = null,
    val fileName: String? = null,
    val busy: String? = null,
    val message: String? = null,
    val confirm: Boolean = false,
    val done: Boolean = false,
)

/** Screen 20b, BK-4: open a backup from Drive or a file with the passphrase or recovery key. */
class RestoreVm(private val c: AppContainer, private val m: BackupManager, private val appContext: Context) : ViewModel() {
    val state = MutableStateFlow(RestoreState())
    private var drive: app.trackit.backup.DriveStore? = null

    fun fromDrive(needsUser: (IntentSenderRequest) -> Unit) {
        state.update { RestoreState(source = "drive", busy = "Connecting to Google Drive…") }
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { DriveAuth.authorize(appContext) } }
            o.onSuccess { r ->
                when (r) {
                    is DriveAuth.Outcome.Token -> list(r.value)
                    is DriveAuth.Outcome.NeedsUser -> { state.update { it.copy(busy = null) }; needsUser(IntentSenderRequest.Builder(r.intent.intentSender).build()) }
                }
            }.onFailure { state.update { RestoreState(message = "Google Drive sign-in is not set up in this build yet. Pick the backup file instead.") } }
        }
    }

    fun driveResult(data: Intent?) {
        val t = DriveAuth.fromIntent(appContext, data)
        if (t == null) state.update { RestoreState(message = "Google Drive was not connected.") } else viewModelScope.launch { list(t) }
    }

    private suspend fun list(token: String) {
        state.update { it.copy(busy = "Looking for backups…") }
        val d = app.trackit.backup.DriveStore(token).also { drive = it }
        val r = withContext(Dispatchers.IO) { runCatching { d.list().sortedByDescending { it.name } } }
        r.onSuccess { l -> state.update { it.copy(busy = null, files = l, message = if (l.isEmpty()) "No Track-it backups in your Google Drive." else null) } }
            .onFailure { e -> state.update { it.copy(busy = null, message = BackupManager.words(e)) } }
    }

    fun pick(f: app.trackit.backup.StoredBackup) = state.update { it.copy(picked = f, message = null) }

    fun fromFile(uri: Uri) {
        state.update { RestoreState(source = "file", busy = "Reading the file…") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val name = appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null }
                    name to (appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read that file."))
                }
            }
            r.onSuccess { (n, b) -> state.update { it.copy(busy = null, bytes = b, fileName = n ?: "Backup file") } }
                .onFailure { e -> state.update { it.copy(busy = null, message = e.message ?: "Could not read that file.") } }
        }
    }

    /** First press asks to confirm when this phone already has data; the second restores. */
    fun restore(secret: String, confirmed: Boolean) {
        if (secret.isBlank()) return state.update { it.copy(message = "Type the passphrase or the recovery key.") }
        viewModelScope.launch {
            if (!confirmed && c.repo.observeSettingsOnce()[Settings.ONBOARDED] == "1") { state.update { it.copy(confirm = true) }; return@launch }
            state.update { it.copy(confirm = false, busy = "Restoring…", message = null) }
            val r = runCatching {
                val s = state.value
                val bytes = s.bytes ?: withContext(Dispatchers.IO) { drive!!.get(s.picked!!.id) }
                m.restore(bytes, secret)
                c.repo.putSetting(Settings.ONBOARDED, "1")
                BackupWorker.schedule(appContext)
            }
            r.onSuccess { c.bus.say("Restored. Everything from the backup is back."); state.update { it.copy(busy = null, done = true) } }
                .onFailure { e -> state.update { it.copy(busy = null, message = BackupManager.words(e)) } }
        }
    }

    fun cancelConfirm() = state.update { it.copy(confirm = false) }
}

@Composable
fun RestoreRoute(vm: RestoreVm, back: () -> Unit, done: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::fromFile) }
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> vm.driveResult(if (r.resultCode == Activity.RESULT_OK) r.data else null) }
    LaunchedEffect(s.done) { if (s.done) done() }
    RestoreScreen(s, back, fromDrive = { vm.fromDrive { google.launch(it) } }, fromFile = { file.launch(arrayOf("*/*")) }, pick = vm::pick,
        restore = vm::restore, cancelConfirm = vm::cancelConfirm)
}

@Composable
fun RestoreScreen(
    s: RestoreState, back: () -> Unit, fromDrive: () -> Unit, fromFile: () -> Unit,
    pick: (app.trackit.backup.StoredBackup) -> Unit, restore: (String, Boolean) -> Unit, cancelConfirm: () -> Unit,
) {
    var secret by remember { mutableStateOf("") }
    val chosen = s.bytes != null || s.picked != null
    ScreenFrame(
        top = { TopBar("Restore", back) },
        bottom = {
            if (chosen) BottomActions { PrimaryButton(s.busy ?: "Restore", { restore(secret, false) }, enabled = s.busy == null && secret.isNotBlank()) }
        },
    ) {
        Text("Bring back a backup", style = T.title, color = Ink.text)
        Text("Pick where the backup is, then type the passphrase you set, or your recovery key.", style = T.body, color = Ink.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("From Google Drive", fromDrive, Modifier.weight(1f))
            SecondaryButton("From a file", fromFile, Modifier.weight(1f))
        }
        if (s.busy != null && !chosen) Text(s.busy, style = T.label, color = Ink.textSecondary)
        if (s.files.isNotEmpty()) {
            InkCard(padding = PaddingValues(0.dp)) {
                Column {
                    s.files.take(30).forEachIndexed { i, f ->
                        if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                        val whenText = app.trackit.core.backup.BackupPlan.timeOf(f.name)?.let { t -> "${Fmt.date(t.toLocalDate(), java.time.LocalDate.now())}, ${timeText(t.toLocalTime())}" } ?: f.name
                        FieldRow(TrackitIcons.Cloud, whenText, "%.1f MB".format(f.size / 1_000_000.0), { pick(f) },
                            valueColor = if (s.picked?.id == f.id) Ink.wealth else Ink.textMuted, chevron = false)
                    }
                }
            }
        }
        s.fileName?.let { Text("File: $it", style = T.bodyM, color = Ink.text) }
        s.picked?.let { Text("Backup: ${it.name}", style = T.bodyM, color = Ink.text) }
        if (chosen) InkField(secret, { secret = it }, "Passphrase or recovery key", secret = true)
        s.message?.let { Text(it, style = T.label, color = Ink.warning) }
    }
    if (s.confirm) app.trackit.ui.component.ConfirmDialog(
        "Replace what is on this phone?", "Everything in Track-it on this phone is replaced by the backup. This cannot be undone.", "Replace",
        { restore(secret, true) }, cancelConfirm, danger = true,
    )
}
