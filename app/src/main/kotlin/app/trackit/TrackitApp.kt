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
        encryptIfPlain(context, name, key)
        return Room.databaseBuilder(context, TrackitDb::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(key.toByteArray(Charsets.US_ASCII)))
            // Version 1 only ever existed in test builds before the first release.
            .fallbackToDestructiveMigrationFrom(1)
            .build()
    }

    /** A database written before encryption was added is copied into an encrypted file once, then removed. */
    private fun encryptIfPlain(context: Context, name: String, key: String) {
        val file = context.getDatabasePath(name)
        if (!file.exists() || file.length() < 16) return
        val head = ByteArray(16).also { b -> file.inputStream().use { it.read(b) } }
        if (String(head, Charsets.US_ASCII) != "SQLite format 3\u0000") return
        val tmp = File(file.parentFile, "$name.encrypting")
        tmp.delete()
        val plain = net.zetetic.database.sqlcipher.SQLiteDatabase.openDatabase(
            file.path, ByteArray(0), null, net.zetetic.database.sqlcipher.SQLiteDatabase.OPEN_READWRITE, null, null,
        )
        try {
            val version = plain.version
            plain.rawExecSQL("ATTACH DATABASE '${tmp.path.replace("'", "''")}' AS enc KEY '$key'")
            plain.rawExecSQL("SELECT sqlcipher_export('enc')")
            plain.rawExecSQL("PRAGMA enc.user_version = $version")
            plain.rawExecSQL("DETACH DATABASE enc")
        } finally {
            plain.close()
        }
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(file.path + suffix).delete()
        tmp.renameTo(file)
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
        app.trackit.sms.Notifier.channels(this)
    }
}

val Context.container: AppContainer get() = (applicationContext as TrackitApp).container
