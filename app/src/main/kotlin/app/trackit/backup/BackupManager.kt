package app.trackit.backup

import android.app.PendingIntent
import android.content.Context
import android.net.Uri
import app.trackit.AppContainer
import app.trackit.BuildConfig
import app.trackit.core.backup.BackupCrypto
import app.trackit.core.backup.BackupException
import app.trackit.core.backup.BackupPlan
import app.trackit.core.backup.RecoveryKey
import app.trackit.data.Settings
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Google sign-in for Drive (BK-1). Needs the one-time OAuth setup in docs/DRIVE_SETUP.md. */
object DriveAuth {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** Either a token, or a sign-in screen the user has to see first. */
    sealed interface Outcome { data class Token(val value: String) : Outcome; data class NeedsUser(val intent: PendingIntent) : Outcome }

    fun authorize(ctx: Context): Outcome {
        val r: AuthorizationResult = Tasks.await(Identity.getAuthorizationClient(ctx).authorize(request()), 30, TimeUnit.SECONDS)
        if (r.hasResolution()) return Outcome.NeedsUser(r.pendingIntent!!)
        return Outcome.Token(r.accessToken ?: throw IOException("Google did not give access to Drive."))
    }

    fun fromIntent(ctx: Context, data: android.content.Intent?): String? =
        runCatching { Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(data).accessToken }.getOrNull()
}

/** Status the Backup screen shows (BK-6). */
data class BackupStatus(val lastOk: Long?, val size: Long?, val error: String?, val failedNights: Int)

/** BK-1..BK-7: sets up the keys, makes and stores encrypted backups, and restores them. */
class BackupManager(private val ctx: Context, private val c: AppContainer) {
    private val repo get() = c.repo

    val isSetUp: Boolean get() = c.vault.hasBackupKey

    /** BK-3: makes the backup key and returns the recovery key, to show once. Slow on purpose (key stretching). */
    suspend fun setUp(passphrase: String): String = withContext(Dispatchers.Default) {
        require(passphrase.length >= BackupCrypto.MIN_PASSPHRASE)
        val dk = BackupCrypto.newDataKey()
        val recovery = RecoveryKey.generate()
        c.vault.storeBackupKey(dk, BackupCrypto.envelope(dk, passphrase, recovery))
        recovery
    }

    /** BK-7: new passphrase for future backups; older files still open with the old one or the recovery key. */
    suspend fun changePassphrase(passphrase: String) = withContext(Dispatchers.Default) {
        require(passphrase.length >= BackupCrypto.MIN_PASSPHRASE)
        val dk = c.vault.backupKey() ?: error("Backup is not set up")
        c.vault.storeEnvelope(BackupCrypto.changePassphrase(c.vault.envelope()!!, dk, passphrase))
    }

    /** A new recovery key for future backups; the old one still opens older files. Returns it, to show once. */
    suspend fun newRecoveryKey(): String = withContext(Dispatchers.Default) {
        val dk = c.vault.backupKey() ?: error("Backup is not set up")
        val old = c.vault.envelope()!!
        val recovery = RecoveryKey.generate()
        val fresh = BackupCrypto.envelope(dk, "unused", recovery, passIterations = 1)
        c.vault.storeEnvelope(old.copy(iterRecovery = fresh.iterRecovery, saltRecovery = fresh.saltRecovery, ivRecovery = fresh.ivRecovery, ctRecovery = fresh.ctRecovery))
        recovery
    }

    /** The encrypted file for right now. */
    suspend fun makeFile(): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
        val dk = c.vault.backupKey() ?: error("Backup is not set up")
        val env = c.vault.envelope() ?: error("Backup is not set up")
        val sdb = c.db.openHelper.writableDatabase
        val snapshot = DbSnapshot.dump(sdb)
        val now = repo.now()
        BackupPlan.fileName(now) to BackupCrypto.encrypt(snapshot, dk, env, now.toString(), BuildConfig.VERSION_NAME, sdb.version)
    }

    /** The destination chosen in settings. Drive needs a token, which [driveToken] gives. */
    suspend fun store(driveToken: String? = null): BackupStore {
        val s = repo.observeSettingsOnce()
        return when (s[Settings.BACKUP_DEST]) {
            "folder" -> FolderStore(ctx, Uri.parse(s[Settings.BACKUP_FOLDER] ?: throw IOException("Pick a folder for backups first.")))
            "drive" -> DriveStore(driveToken ?: withContext(Dispatchers.IO) {
                when (val o = DriveAuth.authorize(ctx)) {
                    is DriveAuth.Outcome.Token -> o.value
                    is DriveAuth.Outcome.NeedsUser -> throw IOException("Sign in to Google Drive again from the Backup screen.")
                }
            })
            else -> throw IOException("Choose where backups go first.")
        }
    }

    /** BK-1, BK-5, BK-6: one backup now, then old ones pruned. Records the outcome either way. */
    suspend fun runNow(driveToken: String? = null): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val (name, bytes) = makeFile()
            val st = store(driveToken)
            st.put(name, bytes)
            val all = st.list()
            val gone = BackupPlan.toDelete(all.map { it.name }).toSet()
            all.filter { it.name in gone }.forEach { runCatching { st.delete(it.id) } }
            repo.putSetting(Settings.BACKUP_LAST_OK, System.currentTimeMillis().toString())
            repo.putSetting(Settings.BACKUP_LAST_SIZE, bytes.size.toString())
            repo.putSetting(Settings.BACKUP_LAST_ERROR, null)
            repo.putSetting(Settings.BACKUP_FAILED_NIGHTS, null)
            bytes.size.toLong()
        }.onFailure { e -> repo.putSetting(Settings.BACKUP_LAST_ERROR, words(e)) }
    }

    /** Records a night whose backup never succeeded; returns how many such nights in a row (BK-6). */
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
        )
    }

    /**
     * BK-4: opens [file] with the passphrase or recovery key, then replaces everything on this phone with it.
     * A wrong secret or a damaged file throws before anything changes. This phone's own backup settings are kept,
     * and the backup's key becomes this phone's backup key, so the same passphrase keeps working.
     */
    suspend fun restore(file: ByteArray, secret: String) = withContext(Dispatchers.IO) {
        val opened = withContext(Dispatchers.Default) { BackupCrypto.decrypt(file, secret.trim()) }
        val sdb = c.db.openHelper.writableDatabase
        if (DbSnapshot.schemaOf(opened.snapshot) > sdb.version) throw BackupException(BackupException.Reason.NEWER_VERSION)
        val keep = c.db.settings().all().filter { it.key.startsWith("backup_") }
        DbSnapshot.load(sdb, opened.snapshot)
        c.db.runInTransaction {
            c.db.settings().all().filter { it.key.startsWith("backup_") }.forEach { c.db.settings().remove(it.key) }
            keep.forEach { c.db.settings().put(it) }
        }
        c.vault.storeBackupKey(opened.dataKey, opened.header.envelope)
        c.db.invalidationTracker.refreshVersionsAsync()
    }

    companion object {
        fun words(e: Throwable): String = when (e) {
            is BackupException -> when (e.reason) {
                BackupException.Reason.NOT_A_BACKUP -> "That file is not a Track-it backup."
                BackupException.Reason.NEWER_VERSION -> "That backup was made by a newer Track-it. Update the app first."
                BackupException.Reason.WRONG_SECRET -> "That passphrase or recovery key does not open this backup. Nothing was changed."
                BackupException.Reason.DAMAGED -> "That backup is damaged and cannot be opened. Nothing was changed."
            }
            is IOException -> e.message ?: "Could not reach the backup place."
            else -> e.message ?: "Something went wrong."
        }
    }
}
