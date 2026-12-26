package app.trackit

import android.app.Application
import android.content.Context
import androidx.room.Room
import app.trackit.data.Clock
import app.trackit.data.Repo
import app.trackit.data.TrackitDb
import app.trackit.backup.KeyVault
import app.trackit.backup.KeystoreSealer
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File
import kotlinx.coroutines.launch

/** Everything the app shares, built once (DESIGN §2: manual DI). */
class AppContainer(
    context: Context,
    dbName: String? = "trackit.db",
    val clock: Clock = Clock(),
    val vault: KeyVault = KeyVault(context, KeystoreSealer("trackit_db_kek"), KeystoreSealer("trackit_backup_kek")),
) {
    val db: TrackitDb = DbFactory.open(context, dbName, vault)
    val repo = Repo(db, clock)
    val bus = app.trackit.data.Bus()
    val sms = app.trackit.data.SmsInbox(db, repo)
    val lock = app.trackit.ui.LockState()
}

object DbFactory {
    fun open(context: Context, name: String?, vault: KeyVault): TrackitDb {
        // The in-memory database is only for tests, which read it straight from the test thread.
        if (name == null) return Room.inMemoryDatabaseBuilder(context, TrackitDb::class.java).allowMainThreadQueries().build()
        // SC-1: the file is encrypted by SQLCipher with a key kept in the Android Keystore.
        System.loadLibrary("sqlcipher")
        val key = vault.dbKey()
        val file = context.getDatabasePath(name)
        if (!isPlain(file)) return encrypted(context, name, key)
        return encryptPlain(context, name, key)
    }

    private fun encrypted(context: Context, name: String, key: String): TrackitDb =
        Room.databaseBuilder(context, TrackitDb::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(key.toByteArray(Charsets.US_ASCII)))
            // Version 1 only ever existed in test builds before the first release.
            .fallbackToDestructiveMigrationFrom(1)
            .addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6, TrackitDb.MIGRATION_6_7)
            .build()

    private fun isPlain(file: File): Boolean {
        if (!file.exists() || file.length() < 16) return false
        val head = ByteArray(16).also { b -> file.inputStream().use { it.read(b) } }
        return String(head, Charsets.US_ASCII) == "SQLite format 3\u0000"
    }

    private fun files(base: File) = listOf("", "-wal", "-shm", "-journal").map { File(base.path + it) }

    /**
     * A database written before encryption was added is brought up to date as plain SQLite, copied row by row into a
     * new encrypted file with the same code that restores backups, and only then removed. If anything fails the
     * plain file is put back, so no data is lost.
     */
    private fun encryptPlain(context: Context, name: String, key: String): TrackitDb {
        val plain = Room.databaseBuilder(context, TrackitDb::class.java, name).fallbackToDestructiveMigrationFrom(1).addMigrations(TrackitDb.MIGRATION_2_3, TrackitDb.MIGRATION_3_4, TrackitDb.MIGRATION_4_5, TrackitDb.MIGRATION_5_6, TrackitDb.MIGRATION_6_7).build()
        val snapshot = try { app.trackit.backup.DbSnapshot.dump(plain.openHelper.writableDatabase) } finally { plain.close() }
        val file = context.getDatabasePath(name)
        val kept = File(file.parentFile, "$name.plain")
        files(kept).forEach { it.delete() }
        files(file).zip(files(kept)).forEach { (f, k) -> if (f.exists()) f.renameTo(k) }
        return try {
            encrypted(context, name, key).also { db -> app.trackit.backup.DbSnapshot.load(db.openHelper.writableDatabase, snapshot) }
                .also { files(kept).forEach { it.delete() } }
        } catch (e: Throwable) {
            files(file).forEach { it.delete() }
            files(kept).zip(files(file)).forEach { (k, f) -> if (k.exists()) k.renameTo(f) }
            throw e
        }
    }
}

class TrackitApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        app.trackit.work.PostDueWorker.schedule(this)
        app.trackit.sms.SmsCatchUpWorker.schedule(this)
        app.trackit.work.ValueReminderWorker.schedule(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { app.trackit.work.BackupWorker.ensureScheduled(this@TrackitApp) }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { app.trackit.sms.SmsCatchUpWorker.rereadIfNew(this@TrackitApp) } }
        // R14-1: once, bring credit cards into net worth so what is owed on them comes off.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { with(app.trackit.data.Round14) { container.repo.once() } } }
        app.trackit.sms.Notifier.channels(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as TrackitApp).container
