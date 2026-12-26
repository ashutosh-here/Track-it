package app.trackit.backup

import app.trackit.data.saveRestoreNeeds
import app.trackit.data.backfillHistory
import app.trackit.data.round14Once
import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import app.trackit.AppContainer
import app.trackit.BuildConfig
import app.trackit.core.backup.BackupException
import app.trackit.core.backup.BackupZip
import app.trackit.core.backup.DailyBackups
import app.trackit.core.backup.Manifest
import app.trackit.data.Settings
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/** Google sign-in for Drive (R5-5). Works only after the one-time Google Cloud setup in docs/DRIVE_SETUP.md. */
object DriveAuth {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val SETUP_NEEDED = "Google Drive needs a one-time Google setup before this build can use it. Back up to a phone folder for now."
    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Either a token, or a sign-in screen the user has to see first. */
    sealed interface Outcome { data class Token(val value: String) : Outcome; data class NeedsUser(val intent: PendingIntent) : Outcome }

    fun authorize(ctx: Context): Outcome {
        val r: AuthorizationResult = try {
            Tasks.await(Identity.getAuthorizationClient(ctx).authorize(request()), 30, TimeUnit.SECONDS)
        } catch (e: ExecutionException) { throw e.cause ?: e }
        if (r.hasResolution()) return Outcome.NeedsUser(r.pendingIntent!!)
        return Outcome.Token(r.accessToken ?: throw IOException("Google did not give access to Drive."))
    }

    fun fromIntent(ctx: Context, data: android.content.Intent?): Result<String> =
        runCatching { Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data).accessToken ?: throw IOException("Google did not give access to Drive.") }

    /** Plain words for a failed sign-in. Code 10 (developer error) and similar mean the app's Google setup is missing. */
    fun words(e: Throwable): String = when {
        e is ApiException && e.statusCode == 12501 -> "Google sign-in was closed before it finished."
        e is ApiException && e.statusCode == 7 -> "No internet. Try again when the phone is online."
        e is ApiException -> SETUP_NEEDED
        e is IOException -> e.message ?: "Could not reach Google Drive."
        else -> SETUP_NEEDED
    }
}

/** What the Backup screen shows (R5-4..R5-7). */
data class BackupStatus(
    val lastOk: Long?, val size: Long?, val error: String?, val failedNights: Int,
    val driveLastOk: Long? = null, val driveError: String? = null, val lastPath: String? = null,
)

/** R5-4..R5-7: daily backups to a phone folder (zip locked with a 4-digit PIN), to Google Drive (no PIN), or both. */
class BackupManager(private val ctx: Context, private val c: AppContainer) {
    private val repo get() = c.repo

    val hasPin: Boolean get() = c.vault.hasBackupPin

    fun setPin(pin: String) {
        require(DailyBackups.validPin(pin)) { "The PIN is 4 digits." }
        c.vault.storeBackupPin(pin)
    }

    /** Which places are switched on. Round 2-4 phones had one "dest"; it is read once into the two switches. */
    suspend fun targets(): Pair<Boolean, Boolean> {
        val s = repo.observeSettingsOnce()
        if (s[Settings.BACKUP_TO_FOLDER] == null && s[Settings.BACKUP_TO_DRIVE] == null && s[Settings.BACKUP_DEST] != null) {
            repo.putSetting(Settings.BACKUP_TO_FOLDER, if (s[Settings.BACKUP_DEST] == "folder" && s[Settings.BACKUP_FOLDER] != null) "1" else "0")
            repo.putSetting(Settings.BACKUP_TO_DRIVE, "0") // Drive never worked before round 5, so it starts off
            repo.putSetting(Settings.BACKUP_DEST, null)
            return targets()
        }
        val folder = s[Settings.BACKUP_TO_FOLDER] == "1" && s[Settings.BACKUP_FOLDER] != null
        val drive = s[Settings.BACKUP_TO_DRIVE] == "1" && s[Settings.BACKUP_DRIVE_OK] == "1"
        return folder to drive
    }

    fun folder(uri: Uri) = BackupFolder(ctx, uri)

    /** The whole database, with a manifest of how many rows each table has. */
    suspend fun payload(): Pair<ByteArray, Manifest> = withContext(Dispatchers.IO) {
        val sdb = c.db.openHelper.writableDatabase
        val snapshot = DbSnapshot.dump(sdb)
        val counts = DbSnapshot.tables(sdb).associateWith { t -> sdb.query("SELECT COUNT(*) FROM `$t`").use { cur -> cur.moveToFirst(); cur.getInt(0) } }
        snapshot to Manifest(BackupZip.APP, BuildConfig.VERSION_NAME, sdb.version, repo.now().toString(), counts)
    }

    suspend fun zip(pin: String?): ByteArray = withContext(Dispatchers.IO) { val (s, m) = payload(); BackupZip.make(s, m, pin) }

    /** R5-4: today's locked zip into [dir], then old ones pruned. Returns the file size. */
    suspend fun backUpToFolder(dir: BackupFolder): Long = withContext(Dispatchers.IO) {
        val pin = c.vault.backupPin() ?: throw IOException("Set a 4-digit backup PIN first.")
        val bytes = zip(pin)
        val day = repo.today()
        val path = dir.put(day, bytes)
        runCatching { dir.prune(day) }
        repo.putSetting(Settings.BACKUP_LAST_OK, System.currentTimeMillis().toString())
        repo.putSetting(Settings.BACKUP_LAST_SIZE, bytes.size.toString())
        repo.putSetting(Settings.BACKUP_LAST_ERROR, null)
        repo.putSetting(Settings.BACKUP_FAILED_NIGHTS, null)
        repo.putSetting(Settings.BACKUP_PATH, path)
        bytes.size.toLong()
    }

    /** R5-5: today's zip (no PIN) to Google Drive, then old ones pruned there too. */
    suspend fun backUpToDrive(token: String? = null): Long = withContext(Dispatchers.IO) {
        val t = token ?: when (val o = DriveAuth.authorize(ctx)) {
            is DriveAuth.Outcome.Token -> o.value
            is DriveAuth.Outcome.NeedsUser -> throw IOException("Sign in to Google Drive again from the Backup screen.")
        }
        val d = DriveStore(t)
        val bytes = zip(null)
        val day = repo.today()
        d.put(DailyBackups.fileName(day), bytes)
        runCatching {
            val all = d.list()
            val gone = DailyBackups.toDelete(all.mapNotNull { DailyBackups.dayOf(it.name) }, day).toSet()
            all.filter { DailyBackups.dayOf(it.name) in gone }.forEach { d.delete(it.id) }
        }
        repo.putSetting(Settings.BACKUP_DRIVE_LAST_OK, System.currentTimeMillis().toString())
        repo.putSetting(Settings.BACKUP_DRIVE_ERROR, null)
        bytes.size.toLong()
    }

    /** The phone-folder backup, recording the outcome either way. */
    suspend fun runFolder(): Result<Long> = runCatching {
        val uri = repo.setting(Settings.BACKUP_FOLDER) ?: throw IOException("Pick a folder on this phone first.")
        backUpToFolder(folder(Uri.parse(uri)))
    }.onFailure { e -> repo.putSetting(Settings.BACKUP_LAST_ERROR, words(e)) }

    suspend fun runDrive(token: String? = null): Result<Long> = runCatching { backUpToDrive(token) }
        .onFailure { e -> repo.putSetting(Settings.BACKUP_DRIVE_ERROR, if (e is IOException) words(e) else DriveAuth.words(e)) }

    /** "Back up now": every place that is switched on. Fails only if every one failed. */
    suspend fun runNow(): Result<Long> {
        val (folder, drive) = targets()
        if (!folder && !drive) return Result.failure(IOException("Choose where backups go first."))
        val results = listOfNotNull(if (folder) runFolder() else null, if (drive) runDrive() else null)
        return results.firstOrNull { it.isSuccess } ?: results.first()
    }

    /** Records a day whose backup never succeeded; returns how many such days in a row. */
    suspend fun failedNight(): Int {
        val today = repo.today().toString()
        val nights = (repo.setting(Settings.BACKUP_FAILED_NIGHTS)?.split(",")?.filter { it.isNotBlank() } ?: emptyList()).toMutableSet()
        nights += today
        repo.putSetting(Settings.BACKUP_FAILED_NIGHTS, nights.sorted().joinToString(","))
        return nights.size
    }

    suspend fun status(): BackupStatus {
        val s = repo.observeSettingsOnce()
        return BackupStatus(
            s[Settings.BACKUP_LAST_OK]?.toLongOrNull(), s[Settings.BACKUP_LAST_SIZE]?.toLongOrNull(), s[Settings.BACKUP_LAST_ERROR],
            s[Settings.BACKUP_FAILED_NIGHTS]?.split(",")?.count { it.isNotBlank() } ?: 0,
            s[Settings.BACKUP_DRIVE_LAST_OK]?.toLongOrNull(), s[Settings.BACKUP_DRIVE_ERROR], s[Settings.BACKUP_PATH],
        )
    }

    /**
     * R5-8: opens [file] (one daily zip, or a zip of the whole backups folder) and replaces everything on this phone
     * with it. A missing or wrong PIN or a damaged file throws before anything changes. This phone's own backup
     * settings are kept; if this phone has no PIN yet, the PIN that opened the backup becomes its backup PIN.
     */
    suspend fun restore(file: ByteArray, pin: String?) = withContext(Dispatchers.IO) {
        val sdb = c.db.openHelper.writableDatabase
        val opened = withContext(Dispatchers.Default) { BackupZip.open(file, pin?.trim()?.ifEmpty { null }, sdb.version) }
        if (DbSnapshot.schemaOf(opened.snapshot) > sdb.version) throw BackupException(BackupException.Reason.NEWER_VERSION)
        val keep = c.db.settings().all().filter { it.key.startsWith("backup_") }
        val fromSchema = DbSnapshot.schemaOf(opened.snapshot)
        val issues = DbSnapshot.load(sdb, opened.snapshot)
        // R7-7: a backup from before round 7 has no "Paid from"; payroll items start as cut from salary, as on update.
        if (fromSchema in 1..4) runCatching { app.trackit.data.TrackitDb.MIGRATION_4_5_PAYROLL.let(sdb::execSQL) }
        // R13-8a: a backup from before round 13 has each goal in one place with one repeating amount; move them as on update.
        if (fromSchema in 1..6) app.trackit.data.TrackitDb.MIGRATION_6_7_DATA.forEach { q -> runCatching { sdb.execSQL(q) } }
        c.db.runInTransaction {
            c.db.settings().all().filter { it.key.startsWith("backup_") }.forEach { c.db.settings().remove(it.key) }
            keep.forEach { c.db.settings().put(it) }
        }
        if (!c.vault.hasBackupPin && pin != null && DailyBackups.validPin(pin.trim())) c.vault.storeBackupPin(pin.trim())
        c.db.invalidationTracker.refreshVersionsAsync()
        // R7-9: what the restore had to fill in or leave out, and wealth items that need details, listed for the owner.
        runCatching { c.repo.saveRestoreNeeds(issues, fromSchema) }
        // A backup from before round 7 has no opening values on its net worth line (R7-21); a current one is an exact copy.
        if (fromSchema in 1..4) runCatching { c.repo.backfillHistory() }
        // R14-1: a backup made before round 14 has no mark that its cards were brought into net worth; do it as on update.
        runCatching { c.repo.round14Once() }
        opened.manifest
    }

    companion object {
        fun words(e: Throwable): String = when (e) {
            is BackupException -> when (e.reason) {
                BackupException.Reason.NOT_A_BACKUP -> "That file is not a Track-it backup."
                BackupException.Reason.NEWER_VERSION -> "That backup was made by a newer Track-it. Update the app first."
                BackupException.Reason.NEEDS_PIN -> "Type the 4-digit backup PIN to open this backup."
                BackupException.Reason.WRONG_PIN -> "That PIN does not open this backup. Nothing was changed."
                BackupException.Reason.DAMAGED -> "That backup is damaged and cannot be opened. Nothing was changed."
            }
            is IOException -> e.message ?: "Could not reach the backup place."
            else -> e.message ?: "Something went wrong."
        }
    }
}
