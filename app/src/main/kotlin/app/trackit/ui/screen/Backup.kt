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
import app.trackit.core.backup.BackupZip
import app.trackit.core.backup.DailyBackups
import app.trackit.ui.theme.AppIcons
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.documentfile.provider.DocumentFile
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
    /** "pin" while the PIN dialog is open. */
    val dialog: String? = null,
)

data class BackupState(
    val ui: BackupUi = BackupUi(),
    val on: Boolean = false,
    val time: LocalTime = LocalTime.of(2, 0),
    val wifi: Boolean = true,
    val charging: Boolean = false,
    /** Switches as the user set them. */
    val toFolder: Boolean = false,
    val toDrive: Boolean = false,
    val folderName: String? = null,
    val driveOk: Boolean = false,
    val hasPin: Boolean = false,
    val status: BackupStatus = BackupStatus(null, null, null, 0),
) {
    val folderReady get() = toFolder && folderName != null && hasPin
    val driveReady get() = toDrive && driveOk
    val canBackUp get() = folderReady || driveReady
}

/** Screen 20, R5-4..R5-7: daily backup to a phone folder (locked with a 4-digit PIN), Google Drive, or both. */
class BackupVm(private val c: AppContainer, private val m: BackupManager, private val appContext: Context) : ViewModel() {
    private val ui = MutableStateFlow(BackupUi())
    private val status = MutableStateFlow(BackupStatus(null, null, null, 0))
    private val pin = MutableStateFlow(m.hasPin)

    val state: StateFlow<BackupState> = combine(ui, c.repo.observeSettings(), status, pin) { u, s, st, hasPin ->
        BackupState(
            u, s[Settings.BACKUP_ON] == "1", s[Settings.BACKUP_TIME]?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: LocalTime.of(2, 0),
            s[Settings.BACKUP_WIFI] != "0", s[Settings.BACKUP_CHARGING] == "1",
            s[Settings.BACKUP_TO_FOLDER] == "1", s[Settings.BACKUP_TO_DRIVE] == "1",
            s[Settings.BACKUP_FOLDER]?.let { folderName(Uri.parse(it)) }, s[Settings.BACKUP_DRIVE_OK] == "1", hasPin, st,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupState())

    init { viewModelScope.launch { m.targets(); refresh() } }

    private fun folderName(uri: Uri): String = runCatching {
        DocumentFile.fromTreeUri(appContext, uri)?.name
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "Picked folder"

    private suspend fun refresh() { status.value = m.status() }
    private fun say(text: String?) = ui.update { it.copy(message = text, busy = null) }

    private fun set(key: String, value: String?) = viewModelScope.launch {
        c.repo.putSetting(key, value)
        BackupWorker.schedule(appContext) // re-plan with the new choice
    }

    /** Turning a place on also turns the daily backup on, and sets 2 AM if no time was chosen. */
    private suspend fun daily() {
        if (c.repo.setting(Settings.BACKUP_ON) == null) c.repo.putSetting(Settings.BACKUP_ON, "1")
        if (c.repo.setting(Settings.BACKUP_TIME) == null) c.repo.putSetting(Settings.BACKUP_TIME, "02:00")
        BackupWorker.schedule(appContext)
    }

    fun daily(on: Boolean) = set(Settings.BACKUP_ON, if (on) "1" else "0")
    fun time(t: LocalTime) = set(Settings.BACKUP_TIME, t.toString())
    fun wifi(on: Boolean) = set(Settings.BACKUP_WIFI, if (on) "1" else "0")
    fun charging(on: Boolean) = set(Settings.BACKUP_CHARGING, if (on) "1" else "0")

    /** Phone folder switch. On needs a folder and a PIN; [pickFolder] opens Android's folder picker. */
    fun folderSwitch(on: Boolean, pickFolder: () -> Unit) {
        viewModelScope.launch {
            if (!on) { c.repo.putSetting(Settings.BACKUP_TO_FOLDER, "0"); BackupWorker.schedule(appContext); return@launch }
            if (c.repo.setting(Settings.BACKUP_FOLDER) == null) { pickFolder(); return@launch }
            c.repo.putSetting(Settings.BACKUP_TO_FOLDER, "1")
            if (!m.hasPin) ui.update { it.copy(dialog = "pin") }
            daily()
        }
    }

    fun folder(ctx: Context, uri: Uri) = viewModelScope.launch {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        c.repo.putSetting(Settings.BACKUP_FOLDER, uri.toString())
        c.repo.putSetting(Settings.BACKUP_TO_FOLDER, "1")
        daily()
        if (!m.hasPin) ui.update { it.copy(dialog = "pin", message = null) } else say("Backups will go to ${folderName(uri)}/${DailyBackups.ROOT}.")
    }

    /** For tests and the folder picker: use [uri] without asking Android to keep the permission. */
    fun openPin() = ui.update { it.copy(dialog = "pin", message = null) }
    fun closeDialog() = ui.update { it.copy(dialog = null) }

    /** R5-6: two fields must match and be 4 digits. Returns the problem in words, or null when saved. */
    fun savePin(first: String, again: String): String? {
        val a = first.trim(); val b = again.trim()
        if (!DailyBackups.validPin(a)) return "The PIN is 4 digits."
        if (a != b) return "The two PINs are not the same."
        m.setPin(a)
        pin.value = true
        ui.update { it.copy(dialog = null, message = "Backup PIN set. Phone folder backups are locked with it.") }
        return null
    }

    /** Google Drive switch: on asks Google for access; [needsUser] shows Google's own sign-in screen. */
    fun driveSwitch(on: Boolean, ctx: Context, needsUser: (IntentSenderRequest) -> Unit) {
        if (!on) { set(Settings.BACKUP_TO_DRIVE, "0"); return }
        ui.update { it.copy(busy = "Connecting to Google Drive…", message = null) }
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { DriveAuth.authorize(ctx) } }
            o.onSuccess { r ->
                when (r) {
                    is DriveAuth.Outcome.Token -> driveReady()
                    is DriveAuth.Outcome.NeedsUser -> { ui.update { it.copy(busy = null) }; needsUser(IntentSenderRequest.Builder(r.intent.intentSender).build()) }
                }
            }.onFailure { e -> driveFailed(DriveAuth.words(e)) }
        }
    }

    fun driveResult(ctx: Context, data: Intent?) {
        DriveAuth.fromIntent(ctx, data).onSuccess { viewModelScope.launch { driveReady() } }.onFailure { e -> viewModelScope.launch { driveFailed(DriveAuth.words(e)) } }
    }

    private suspend fun driveFailed(why: String) {
        c.repo.putSetting(Settings.BACKUP_TO_DRIVE, "0")
        c.repo.putSetting(Settings.BACKUP_DRIVE_OK, null)
        say(why)
    }

    private suspend fun driveReady() {
        c.repo.putSetting(Settings.BACKUP_DRIVE_OK, "1")
        c.repo.putSetting(Settings.BACKUP_TO_DRIVE, "1")
        daily()
        say("Backups will also go to your Google Drive, in a Track-it backups folder.")
    }

    fun backUpNow() {
        ui.update { it.copy(busy = "Backing up…", message = null) }
        viewModelScope.launch {
            val r = m.runNow()
            refresh()
            val st = status.value
            say(r.fold({ "Backed up, ${Formatter.formatShortFileSize(appContext, it)}." + (st.lastPath?.let { p -> " Saved as $p." } ?: "") }, { BackupManager.words(it) }))
        }
    }
}

@Composable
fun BackupRoute(vm: BackupVm, back: () -> Unit, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val s by vm.state.collectAsStateWithLifecycle()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { vm.folder(ctx, it) } }
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.driveResult(ctx, if (r.resultCode == Activity.RESULT_OK) r.data else null)
    }
    BackupScreen(s, vm, back, go, pickFolder = { folder.launch(null) }, drive = { on -> vm.driveSwitch(on, ctx) { google.launch(it) } })
}

private val clock12 = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
fun timeText(t: LocalTime): String = t.format(clock12).replace("am", "AM").replace("pm", "PM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(s: BackupState, vm: BackupVm, back: () -> Unit, go: (String) -> Unit, pickFolder: () -> Unit, drive: (Boolean) -> Unit) {
    var dialog by remember { mutableStateOf("") }
    val u = s.ui
    ScreenFrame(
        top = { TopBar("Backup", back) },
        bottom = {
            BottomActions {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Restore", { go(Routes.RESTORE) }, Modifier.weight(1f).testTag("go_restore"))
                    PrimaryButton(u.busy ?: "Back up now", vm::backUpNow, Modifier.weight(1f).testTag("backup_now"), enabled = u.busy == null && s.canBackUp)
                }
            }
        },
    ) {
        StatusCard(s)
        u.message?.let { Text(it, style = T.label, color = Ink.textSecondary, modifier = Modifier.testTag("backup_message")) }
        SectionLabel("Save to")
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow(
                    "Folder on this phone",
                    when { s.folderName == null -> "Pick a folder. No Google needed."; !s.hasPin -> "${s.folderName} · set a PIN to start"; else -> "${s.folderName}/${DailyBackups.ROOT} · locked with your PIN" },
                    s.toFolder, { vm.folderSwitch(it, pickFolder) }, Modifier.testTag("target_folder"),
                )
                if (s.toFolder && s.folderName != null) {
                    Divider()
                    FieldRow(TrackitIcons.File, "Folder", s.folderName, pickFolder)
                }
                Divider()
                ToggleRow(
                    "Google Drive",
                    when { s.driveOk -> "Signed in · no PIN, your Google account protects it"; else -> "Needs a one-time Google setup. Tap to try." },
                    s.toDrive && s.driveOk, drive, Modifier.testTag("target_drive"),
                )
            }
        }
        SectionLabel("When")
        InkCard(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            Column {
                ToggleRow("Back up every day", null, s.on, vm::daily, Modifier.testTag("backup_daily"))
                Divider()
                Row(Modifier.testTag("backup_time")) { FieldRow(TrackitIcons.Clock, "At", timeText(s.time), { dialog = "time" }) }
                Divider()
                ToggleRow("Drive only on Wi-Fi", "A missed backup runs when the phone is next online", s.wifi, vm::wifi)
                Divider()
                ToggleRow("Only while charging", null, s.charging, vm::charging)
            }
        }
        SectionLabel("Backup PIN")
        InkCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(TrackitIcons.Lock, null, tint = Ink.wealth, modifier = Modifier.size(20.dp))
                Text(if (s.hasPin) "PIN set" else "No PIN yet", style = T.bodyM, color = Ink.text, modifier = Modifier.weight(1f).testTag("pin_state"))
                app.trackit.ui.component.SmallButton(if (s.hasPin) "Change PIN" else "Set PIN", vm::openPin, modifier = Modifier.testTag("pin_open"))
            }
            Text("Phone folder backups are zips locked with this 4-digit PIN. 7-Zip or WinRAR opens them with the same PIN.", style = T.label, color = Ink.textSecondary)
        }
    }
    if (u.dialog == "pin") PinDialog(s.hasPin, vm::savePin, vm::closeDialog)
    if (dialog == "time") {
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
                    TextButton({ vm.time(LocalTime.of(st.hour, st.minute)); dialog = "" }, Modifier.testTag("time_done")) { Text("Done", color = Ink.wealth) }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) = Text(text, style = T.label, color = Ink.textMuted, modifier = Modifier.padding(top = 4.dp))

/** R5-6: a 4-digit field with its own eye, a number keypad and no autocorrect. */
@Composable
fun PinField(value: String, onChange: (String) -> Unit, placeholder: String, tag: String, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(shape).background(Ink.surface).border(1.dp, Ink.outline, shape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = { v -> onChange(v.filter(Char::isDigit).take(DailyBackups.PIN_LENGTH)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, autoCorrectEnabled = false),
            visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
            textStyle = T.bar.copy(color = Ink.text, letterSpacing = androidx.compose.ui.unit.TextUnit(6f, androidx.compose.ui.unit.TextUnitType.Sp)),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink.wealth),
            modifier = Modifier.weight(1f).padding(vertical = 14.dp).testTag(tag),
            decorationBox = { inner -> if (value.isEmpty()) Text(placeholder, style = T.body, color = Ink.textMuted); inner() },
        )
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable { show = !show }.testTag("${tag}_eye"),
            contentAlignment = Alignment.Center,
        ) { Icon(AppIcons.get(if (show) "eyeoff" else "eye"), if (show) "Hide PIN" else "Show PIN", tint = Ink.textSecondary, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun PinDialog(change: Boolean, save: (String, String) -> String?, dismiss: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Ink.surfaceRaised).padding(20.dp).testTag("pin_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (change) "New backup PIN" else "Set a backup PIN", style = T.bar, color = Ink.text)
            Text("4 digits. It locks every backup saved to your phone folder.", style = T.label, color = Ink.textSecondary)
            PinField(a, { a = it; problem = null }, "PIN", "pin_1")
            PinField(b, { b = it; problem = null }, "Type it again", "pin_2")
            val live = when { b.length == 4 && a.length == 4 && a != b -> "The two PINs are not the same."; else -> problem }
            live?.let { Text(it, style = T.label, color = Ink.warning, modifier = Modifier.testTag("pin_problem")) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(TrackitIcons.Warning, null, tint = Ink.spend, modifier = Modifier.size(18.dp))
                Text(
                    "If you forget this PIN, the backups cannot be opened. There is no way to recover it." +
                        if (change) " Older backups still need the old PIN." else "",
                    style = T.label, color = Ink.spend,
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(dismiss) { Text("Cancel", color = Ink.textSecondary) }
                TextButton({ problem = save(a, b) }, Modifier.testTag("pin_save"), enabled = a.length == 4 && b.length == 4) { Text("Save PIN", color = if (a.length == 4 && b.length == 4) Ink.wealth else Ink.textMuted) }
            }
        }
    }
}

@Composable
private fun StatusCard(s: BackupState) {
    val st = s.status
    val err = if (s.folderReady) st.error else null
    InkCard(modifier = Modifier.testTag("backup_status")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (err != null) Ink.surfaceRaised else Ink.wealthTint), contentAlignment = Alignment.Center) {
                Icon(if (err != null) TrackitIcons.Warning else TrackitIcons.Cloud, null, tint = if (err != null) Ink.warning else Ink.wealth, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                val last = listOfNotNull(st.lastOk.takeIf { s.folderReady }, st.driveLastOk.takeIf { s.driveReady }).maxOrNull()
                val title = when {
                    !s.canBackUp -> "Backups are off"
                    last == null -> "Not backed up yet"
                    else -> {
                        val d = Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault())
                        val today = java.time.LocalDate.now()
                        when (d.toLocalDate()) { today -> "Backed up today, ${timeText(d.toLocalTime())}"; today.minusDays(1) -> "Backed up yesterday"; else -> "Backed up on ${Fmt.date(d.toLocalDate(), today)}" }
                    }
                }
                Text(title, style = T.bodyM, color = Ink.text, modifier = Modifier.testTag("backup_title"))
                val sub = when {
                    err != null -> err
                    !s.canBackUp -> "Turn on a phone folder or Google Drive below"
                    s.on -> "Every day at ${timeText(s.time)}" + listOfNotNull(" · phone folder".takeIf { s.folderReady }, " · Drive".takeIf { s.driveReady }).joinToString("")
                    else -> "Daily backup is off. Back up now still works."
                }
                Text(sub, style = T.small, color = if (err != null) Ink.warning else Ink.textMuted)
                if (s.driveReady && st.driveError != null) Text("Drive: ${st.driveError}", style = T.small, color = Ink.warning)
            }
        }
    }
}

data class RestoreState(
    val source: String? = null,          // "drive", "file" or "folder"
    val files: List<app.trackit.backup.StoredBackup> = emptyList(),
    val folderItems: List<app.trackit.backup.BackupFolder.Item> = emptyList(),
    val picked: String? = null,          // id of the picked Drive file or folder item path
    val bytes: ByteArray? = null,
    val fileName: String? = null,
    val needsPin: Boolean = false,
    val busy: String? = null,
    val message: String? = null,
    val confirm: Boolean = false,
    val done: Boolean = false,
    /** R7-9: the restore left a "Needs details" list. */
    val needs: Boolean = false,
)

/** Screen 20b, R5-8: bring back a daily zip, a zip of the whole backups folder, a folder, or a Drive backup. */
class RestoreVm(private val c: AppContainer, private val m: BackupManager, private val appContext: Context) : ViewModel() {
    val state = MutableStateFlow(RestoreState())
    private var drive: app.trackit.backup.DriveStore? = null
    private var folder: app.trackit.backup.BackupFolder? = null

    fun fromDrive(needsUser: (IntentSenderRequest) -> Unit) {
        state.update { RestoreState(source = "drive", busy = "Connecting to Google Drive…") }
        viewModelScope.launch {
            val o = withContext(Dispatchers.IO) { runCatching { DriveAuth.authorize(appContext) } }
            o.onSuccess { r ->
                when (r) {
                    is DriveAuth.Outcome.Token -> list(r.value)
                    is DriveAuth.Outcome.NeedsUser -> { state.update { it.copy(busy = null) }; needsUser(IntentSenderRequest.Builder(r.intent.intentSender).build()) }
                }
            }.onFailure { e -> state.update { RestoreState(message = DriveAuth.words(e)) } }
        }
    }

    fun driveResult(data: Intent?) {
        DriveAuth.fromIntent(appContext, data).onSuccess { t -> viewModelScope.launch { list(t) } }.onFailure { e -> state.update { RestoreState(message = DriveAuth.words(e)) } }
    }

    private suspend fun list(token: String) {
        state.update { it.copy(busy = "Looking for backups…") }
        val d = app.trackit.backup.DriveStore(token).also { drive = it }
        val r = withContext(Dispatchers.IO) { runCatching { d.list().sortedByDescending { it.name } } }
        r.onSuccess { l -> state.update { it.copy(busy = null, files = l, message = if (l.isEmpty()) "No Track-it backups in your Google Drive." else null) }; l.firstOrNull()?.let(::pickDrive) }
            .onFailure { e -> state.update { it.copy(busy = null, message = BackupManager.words(e)) } }
    }

    fun pickDrive(f: app.trackit.backup.StoredBackup) {
        state.update { it.copy(picked = f.id, bytes = null, busy = "Reading the backup…", message = null) }
        load(f.name) { drive!!.get(f.id) }
    }

    /** A folder: lists every daily backup in it, newest picked. Works on Track-it, backups, or any folder above them. */
    fun fromFolder(uri: Uri) = fromFolder(app.trackit.backup.BackupFolder(appContext, uri))

    fun fromFolder(f: app.trackit.backup.BackupFolder) {
        folder = f
        state.update { RestoreState(source = "folder", busy = "Looking for backups…") }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { f.list() } }
            r.onSuccess { l ->
                state.update { it.copy(busy = null, folderItems = l, message = if (l.isEmpty()) "No Track-it backups in that folder. Pick the Track-it folder, or a zip of it." else null) }
                l.firstOrNull()?.let(::pickItem)
            }.onFailure { e -> state.update { it.copy(busy = null, message = BackupManager.words(e)) } }
        }
    }

    fun pickItem(i: app.trackit.backup.BackupFolder.Item) {
        state.update { it.copy(picked = i.path, bytes = null, busy = "Reading the backup…", message = null) }
        load(i.file.name ?: i.path) { folder!!.read(i) }
    }

    /** A single daily zip, or a zip of the whole Track-it folder (the newest backup inside is used). */
    fun fromFile(uri: Uri) {
        state.update { RestoreState(source = "file", busy = "Reading the file…") }
        val name = runCatching {
            appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur -> if (cur.moveToFirst()) cur.getString(0) else null }
        }.getOrNull()
        load(name ?: "Backup file") { appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("Could not read that file.") }
    }

    fun fromBytes(name: String, bytes: ByteArray) {
        state.update { RestoreState(source = "file") }
        load(name) { bytes }
    }

    private fun load(name: String, read: () -> ByteArray) = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) {
            runCatching {
                val b = read()
                val needs = withContext(Dispatchers.Default) {
                    try { BackupZip.open(b, null); false } catch (e: app.trackit.core.backup.BackupException) {
                        if (e.reason == app.trackit.core.backup.BackupException.Reason.NEEDS_PIN) true else throw e
                    }
                }
                b to needs
            }
        }
        r.onSuccess { (b, needs) -> state.update { it.copy(busy = null, bytes = b, fileName = name, needsPin = needs) } }
            .onFailure { e -> state.update { it.copy(busy = null, bytes = null, message = BackupManager.words(e)) } }
    }

    /** First press asks to confirm when this phone already has data; the second restores. */
    fun restore(pin: String, confirmed: Boolean) {
        val s0 = state.value
        if (s0.needsPin && !DailyBackups.validPin(pin)) return state.update { it.copy(message = "Type the 4-digit backup PIN.") }
        viewModelScope.launch {
            if (!confirmed && c.repo.observeSettingsOnce()[Settings.ONBOARDED] == "1") { state.update { it.copy(confirm = true) }; return@launch }
            state.update { it.copy(confirm = false, busy = "Restoring…", message = null) }
            val r = runCatching {
                val man = m.restore(s0.bytes ?: error("Pick a backup first."), pin.ifBlank { null })
                c.repo.putSetting(Settings.ONBOARDED, "1")
                BackupWorker.schedule(appContext)
                man
            }
            r.onSuccess { man ->
                val n = man.counts["txn"]
                c.bus.say("Restored the backup from ${man.created.take(10)}" + (n?.let { ", $it transactions" } ?: "") + ".")
                val needs = c.repo.observeSettingsOnce()[Settings.RESTORE_NEEDS] != null
                state.update { it.copy(busy = null, done = true, needs = needs) }
            }.onFailure { e -> state.update { it.copy(busy = null, message = BackupManager.words(e)) } }
        }
    }

    fun cancelConfirm() = state.update { it.copy(confirm = false) }
}

@Composable
fun RestoreRoute(vm: RestoreVm, back: () -> Unit, done: (needs: Boolean) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::fromFile) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { vm.fromFolder(it) } }
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> vm.driveResult(if (r.resultCode == Activity.RESULT_OK) r.data else null) }
    LaunchedEffect(s.done) { if (s.done) done(s.needs) }
    RestoreScreen(
        s, back, fromDrive = { vm.fromDrive { google.launch(it) } }, fromFile = { file.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")) },
        fromFolder = { tree.launch(null) }, pickDrive = vm::pickDrive, pickItem = vm::pickItem, restore = vm::restore, cancelConfirm = vm::cancelConfirm,
    )
}

@Composable
fun RestoreScreen(
    s: RestoreState, back: () -> Unit, fromDrive: () -> Unit, fromFile: () -> Unit, fromFolder: () -> Unit,
    pickDrive: (app.trackit.backup.StoredBackup) -> Unit, pickItem: (app.trackit.backup.BackupFolder.Item) -> Unit,
    restore: (String, Boolean) -> Unit, cancelConfirm: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    val chosen = s.bytes != null
    val today = java.time.LocalDate.now()
    ScreenFrame(
        top = { TopBar("Restore", back) },
        bottom = {
            if (chosen) BottomActions {
                PrimaryButton(s.busy ?: "Restore", { restore(pin, false) }, Modifier.testTag("restore_go"), enabled = s.busy == null && (!s.needsPin || pin.length == 4))
            }
        },
    ) {
        Text("Bring back a backup", style = T.title, color = Ink.text)
        Text("Pick a backup zip, a zip of the whole Track-it folder, or the folder itself. Phone folder backups ask for your 4-digit PIN.", style = T.body, color = Ink.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("From a file", fromFile, Modifier.weight(1f).testTag("restore_file"))
            SecondaryButton("From a folder", fromFolder, Modifier.weight(1f).testTag("restore_folder"))
        }
        SecondaryButton("From Google Drive", fromDrive, Modifier.testTag("restore_drive"))
        if (s.busy != null && !chosen) Text(s.busy, style = T.label, color = Ink.textSecondary)
        if (s.folderItems.isNotEmpty() || s.files.isNotEmpty()) {
            InkCard(padding = PaddingValues(0.dp), modifier = Modifier.testTag("restore_list")) {
                Column {
                    s.folderItems.take(40).forEachIndexed { i, f ->
                        if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                        FieldRow(TrackitIcons.File, Fmt.date(f.day, today), if (s.picked == f.path) "Picked" else "", { pickItem(f) },
                            valueColor = Ink.wealth, chevron = false)
                    }
                    s.files.take(40).forEachIndexed { i, f ->
                        if (i > 0) Divider(Modifier.padding(horizontal = 16.dp))
                        val whenText = DailyBackups.dayOf(f.name)?.let { Fmt.date(it, today) } ?: f.name
                        FieldRow(TrackitIcons.Cloud, whenText, if (s.picked == f.id) "Picked" else "%.1f MB".format(f.size / 1_000_000.0), { pickDrive(f) },
                            valueColor = if (s.picked == f.id) Ink.wealth else Ink.textMuted, chevron = false)
                    }
                }
            }
        }
        s.fileName?.let { if (chosen) Text("Backup: $it", style = T.bodyM, color = Ink.text, modifier = Modifier.testTag("restore_name")) }
        if (chosen && s.needsPin) PinField(pin, { pin = it }, "4-digit backup PIN", "restore_pin")
        if (chosen && !s.needsPin) Text("This backup has no PIN.", style = T.label, color = Ink.textSecondary)
        s.message?.let { Text(it, style = T.label, color = Ink.warning, modifier = Modifier.testTag("restore_message")) }
    }
    if (s.confirm) app.trackit.ui.component.ConfirmDialog(
        "Replace what is on this phone?", "Everything in Track-it on this phone is replaced by the backup. This cannot be undone.", "Replace",
        { restore(pin, true) }, cancelConfirm, danger = true,
    )
}
