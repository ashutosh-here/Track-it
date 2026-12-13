package app.trackit

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.trackit.backup.BackupManager
import app.trackit.backup.KeyVault
import app.trackit.backup.KeystoreSealer
import app.trackit.core.backup.BackupException
import app.trackit.core.model.Money
import app.trackit.data.HoldingEntity
import app.trackit.data.TrackitDb
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** SC-1 and BK-2..BK-4 on a real phone: Android Keystore, SQLCipher and a full backup and restore. Sample data only. */
@RunWith(AndroidJUnit4::class)
class DeviceSecurityTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val plainHeader = "SQLite format 3\u0000"

    private fun head(f: File) = String(ByteArray(16).also { b -> f.inputStream().use { it.read(b) } }, Charsets.US_ASCII)
    private fun fresh(name: String) { for (s in listOf("", "-wal", "-shm", "-journal")) File(ctx.getDatabasePath(name).path + s).delete() }

    @Test fun keystoreSealerRoundTripsAndHidesTheKey() {
        val s = KeystoreSealer("trackit_test_kek")
        val secret = ByteArray(32) { it.toByte() }
        val sealed = s.seal(secret)
        assertTrue(sealed.size > secret.size)
        assertArrayEquals(secret, s.open(sealed))
        assertArrayEquals(secret, KeystoreSealer("trackit_test_kek").open(sealed))
    }

    @Test fun databaseKeyStaysTheSameAcrossVaults() {
        val a = KeyVault(ctx, KeystoreSealer("trackit_db_kek"), KeystoreSealer("trackit_backup_kek")).dbKey()
        val b = KeyVault(ctx, KeystoreSealer("trackit_db_kek"), KeystoreSealer("trackit_backup_kek")).dbKey()
        assertEquals(64, a.length)
        assertEquals(a, b)
    }

    @Test fun databaseFileIsEncryptedAndReopens() = runBlocking {
        val name = "device-enc-test.db"
        fresh(name)
        val c = AppContainer(ctx, name)
        c.repo.seedIfEmpty()
        val type = c.db.wealth().types().first().id
        c.repo.saveHolding(HoldingEntity(assetTypeId = type, name = "Sample FD", investedPaise = 5_000_000), Money(5_100_000))
        c.db.close()
        assertNotEquals(plainHeader, head(ctx.getDatabasePath(name)))
        val again = AppContainer(ctx, name)
        assertEquals(listOf("Sample FD"), again.db.wealth().holdings().map { it.name })
        again.db.close()
    }

    @Test fun aPlainDatabaseFromAnOlderBuildIsEncryptedInPlace() = runBlocking {
        val name = "device-plain-test.db"
        fresh(name)
        // Plain SQLite with a rollback journal, as a build before encryption would leave it.
        val plain = Room.databaseBuilder(ctx, TrackitDb::class.java, name).allowMainThreadQueries()
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE).build()
        app.trackit.data.Repo(plain, app.trackit.data.Clock()).seedIfEmpty()
        val count = plain.wealth().types().size
        plain.close()
        assertEquals(plainHeader, head(ctx.getDatabasePath(name)))
        val c = AppContainer(ctx, name)
        assertEquals(count, c.db.wealth().types().size)
        c.db.close()
        assertNotEquals(plainHeader, head(ctx.getDatabasePath(name)))
    }

    @Test fun backupAndRestoreWithTheKeystore() = runBlocking {
        val name = "device-backup-test.db"
        fresh(name)
        val c = AppContainer(ctx, name)
        c.repo.seedIfEmpty()
        val m = BackupManager(ctx, c)
        m.setPin("0420")
        assertEquals("0420", c.vault.backupPin())
        val type = c.db.wealth().types().first().id
        c.repo.saveHolding(HoldingEntity(assetTypeId = type, name = "Sample FD", investedPaise = 5_000_000), Money(5_100_000))
        val file = m.zip(c.vault.backupPin())
        c.repo.saveHolding(HoldingEntity(assetTypeId = type, name = "After backup", investedPaise = 100), null)
        try { m.restore(file, "1234"); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.WRONG_PIN, e.reason) }
        try { m.restore(file, null); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.NEEDS_PIN, e.reason) }
        assertEquals(2, c.db.wealth().holdings().size)
        m.restore(file, "0420")
        assertEquals(listOf("Sample FD"), c.db.wealth().holdings().map { it.name })
        c.db.close()
    }
}
