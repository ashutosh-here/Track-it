package app.trackit

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.trackit.backup.BackupManager
import app.trackit.backup.DbSnapshot
import app.trackit.backup.KeyVault
import app.trackit.backup.PlainSealer
import app.trackit.core.backup.BackupException
import app.trackit.core.export.ExportScope
import app.trackit.core.model.Money
import app.trackit.core.period.DateRange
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** R5-4..R5-8 through the real database and BackupManager, and the CSV export (EX-3). Sample figures only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BackupRestoreTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.parse("2026-12-11T02:00").atZone(zone).toInstant().toEpochMilli()
    private lateinit var c: AppContainer
    private lateinit var m: BackupManager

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
        m.setPin("0420")
        hold("Sample FD", 50_000)
        val file = m.zip("0420")
        hold("Made after the backup", 1_000)
        c.repo.putSetting(Settings.BACKUP_TIME, "03:30")
        c.repo.putSetting(Settings.LOCK_AFTER_MIN, "5")
        val man = m.restore(file, "0420")
        assertEquals(listOf("Sample FD"), names())
        assertEquals("03:30", c.repo.setting(Settings.BACKUP_TIME))
        assertNull(c.repo.setting(Settings.LOCK_AFTER_MIN))
        assertTrue(man.counts.getValue("holding") >= 1)
    }

    @Test fun wrongOrMissingPinChangesNothing() = runBlocking {
        m.setPin("0420")
        hold("Sample FD", 50_000)
        val file = m.zip("0420")
        hold("Extra", 1)
        try { m.restore(file, "0421"); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.WRONG_PIN, e.reason) }
        try { m.restore(file, null); fail() } catch (e: BackupException) { assertEquals(BackupException.Reason.NEEDS_PIN, e.reason) }
        assertEquals(listOf("Extra", "Sample FD"), names())
    }

    @Test fun driveZipHasNoPinAndFreshPhoneTakesThePin() = runBlocking {
        hold("Sample FD", 50_000)
        val drive = m.zip(null)
        hold("Extra", 1)
        m.restore(drive, null)
        assertEquals(listOf("Sample FD"), names())
        assertTrue(!c.vault.hasBackupPin)
        val locked = m.zip("7302")
        m.restore(locked, "7302")
        assertEquals("7302", c.vault.backupPin())
    }

    @Test fun oldDestinationBecomesTheTwoSwitches() = runBlocking {
        c.repo.putSetting(Settings.BACKUP_DEST, "folder")
        c.repo.putSetting(Settings.BACKUP_FOLDER, "content://sample/tree/1")
        assertEquals(true to false, m.targets())
        assertNull(c.repo.setting(Settings.BACKUP_DEST))
    }

    @Test fun csvHasAHeaderAndEachHolding() = runBlocking {
        hold("Sample FD", 50_000)
        val files = CsvExport.build(c.repo, ExportScope.BOTH, DateRange(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 12, 11)), "All time")
        assertEquals(listOf("README.md", "transactions.csv", "holdings.csv", "accounts.csv", "repeating.csv"), files.keys.toList())
        val h = files.entries.first { it.key.contains("holdings") }.value.lines()
        assertTrue(h[0].startsWith("name,type,group,invested,worth"))
        assertTrue(h.any { it.startsWith("Sample FD,Fixed deposit,") && it.contains("50000.00") })
    }
}
