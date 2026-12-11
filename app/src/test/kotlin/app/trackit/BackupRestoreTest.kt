package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.backup.BackupManager
import app.trackit.backup.DbSnapshot
import app.trackit.backup.KeyVault
import app.trackit.backup.PlainSealer
import app.trackit.core.backup.BackupException
import app.trackit.core.model.Money
import app.trackit.data.Clock
import app.trackit.data.HoldingEntity
import app.trackit.data.Settings
import app.trackit.export.CsvExport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.ZoneId

/** BK-2..BK-4 and BK-7 through the real database and BackupManager, and the CSV export (EX-3). Sample figures only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupRestoreTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.parse("2026-12-11T02:00").atZone(zone).toInstant().toEpochMilli()
    private lateinit var c: AppContainer
    private lateinit var m: BackupManager
    private val pass = "sample passphrase one"

    @Before fun setUp() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        c = AppContainer(app, null, Clock(zone) { now }, KeyVault(app, PlainSealer(), PlainSealer()))
        c.repo.seedIfEmpty()
        m = BackupManager(app, c)
    }

    private fun typeId(name: String) = c.db.wealth().types().first { it.name == name }.id
    private fun names() = c.db.wealth().holdings().map { it.name }.sorted()
    private suspend fun hold(name: String, rupees: Long) =
        c.repo.saveHolding(HoldingEntity(assetTypeId = typeId("Fixed deposit"), name = name, investedPaise = rupees * 100), Money(rupees * 100))

    @Test fun snapshotRoundTripsEveryRow() = runBlocking {
        hold("Sample FD", 50_000)
        val sdb = c.db.openHelper.writableDatabase
        val before = DbSnapshot.dump(sdb)
        hold("Another FD", 10_000)
        DbSnapshot.load(sdb, before)
        assertEquals(listOf("Sample FD"), names())
        assertEquals(String(before), String(DbSnapshot.dump(sdb)))
    }

    @Test fun restoreBringsBackDataAndKeepsThisPhonesBackupSettings() = runBlocking {
        m.setUp(pass)
        hold("Sample FD", 50_000)
        val (name, file) = m.makeFile()
        assertTrue(name.endsWith(".tib"))
        hold("Made after the backup", 1_000)
        c.repo.putSetting(Settings.BACKUP_TIME, "03:30")
        c.repo.putSetting(Settings.LOCK_AFTER_MIN, "5")
        m.restore(file, pass)
        assertEquals(listOf("Sample FD"), names())
        assertEquals("03:30", c.repo.setting(Settings.BACKUP_TIME))
        assertNull(c.repo.setting(Settings.LOCK_AFTER_MIN))
    }

    @Test fun recoveryKeyOpensTheBackupWithSpacesAndLowerCase() = runBlocking {
        val key = m.setUp(pass)
        hold("Sample FD", 50_000)
        val (_, file) = m.makeFile()
        hold("Extra", 1)
        m.restore(file, app.trackit.core.backup.RecoveryKey.format(key).lowercase())
        assertEquals(listOf("Sample FD"), names())
    }

    @Test fun wrongSecretChangesNothing() = runBlocking {
        m.setUp(pass)
        hold("Sample FD", 50_000)
        val (_, file) = m.makeFile()
        hold("Extra", 1)
        try { m.restore(file, "not the passphrase"); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.WRONG_SECRET, e.reason) }
        assertEquals(listOf("Extra", "Sample FD"), names())
    }

    @Test fun newPassphraseOpensNewBackupsAndOldOnesStillOpenWithTheOld() = runBlocking {
        m.setUp(pass)
        hold("Sample FD", 50_000)
        val (_, old) = m.makeFile()
        m.changePassphrase("a different sample phrase")
        val (_, new) = m.makeFile()
        m.restore(old, pass)
        m.restore(new, "a different sample phrase")
        try { m.restore(new, pass); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.WRONG_SECRET, e.reason) }
    }

    @Test fun csvHasAHeaderAndEachHolding() = runBlocking {
        hold("Sample FD", 50_000)
        val files = CsvExport.build(c.db, c.clock)
        assertEquals(3, files.size)
        val h = files.entries.first { it.key.contains("holdings") }.value.lines()
        assertTrue(h[0].startsWith("name,type,group,invested,worth"))
        assertTrue(h.any { it.startsWith("Sample FD,Fixed deposit,") && it.contains("50000.00") })
    }
}
