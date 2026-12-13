package app.trackit.core.backup

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** R5-4..R5-6 with sample data only. */
class BackupZipTest {
    private val snapshot = """{"schema":4,"tables":{"txn":[{"id":1,"payee":"Sample Grocer","amount":-45000}]}}""".toByteArray()
    private val manifest = Manifest(BackupZip.APP, "0.1.0", 4, "2026-12-13T02:00", mapOf("txn" to 1, "account" to 3))

    @Test fun `locked zip opens only with the pin`() {
        val z = BackupZip.make(snapshot, manifest, "0420")
        assertTrue(BackupZip.needsPin(z))
        assertEquals(BackupException.Reason.NEEDS_PIN, assertFailsWith<BackupException> { BackupZip.open(z, null) }.reason)
        assertEquals(BackupException.Reason.WRONG_PIN, assertFailsWith<BackupException> { BackupZip.open(z, "1234") }.reason)
        val o = BackupZip.open(z, "0420")
        assertContentEquals(snapshot, o.snapshot)
        assertEquals(manifest, o.manifest)
    }

    @Test fun `drive zip has no pin`() {
        val z = BackupZip.make(snapshot, manifest, null)
        assertFalse(BackupZip.needsPin(z))
        assertContentEquals(snapshot, BackupZip.open(z, null).snapshot)
    }

    @Test fun `every wrong four digit pin is refused`() {
        val z = BackupZip.make(snapshot, manifest, "7302")
        for (p in listOf("0000", "7301", "7303", "3027", "9999")) assertFailsWith<BackupException> { BackupZip.open(z, p) }
    }

    @Test fun `standard zip tools see AES-256 with the same pin`() {
        val dir = createTempDirectory("tz").toFile()
        val f = File(dir, "track-it-2026-12-13.zip").apply { writeBytes(BackupZip.make(snapshot, manifest, "0420")) }
        val zf = ZipFile(f, "0420".toCharArray())
        val h = zf.fileHeaders.first { it.fileName == DailyBackups.DATA_ENTRY }
        assertTrue(h.isEncrypted)
        assertEquals(EncryptionMethod.AES, h.encryptionMethod)
        assertEquals(net.lingala.zip4j.model.enums.AesKeyStrength.KEY_STRENGTH_256, h.aesExtraDataRecord.aesKeyStrength)
        zf.extractAll(File(dir, "out").path)
        assertContentEquals(snapshot, File(dir, "out/${DailyBackups.DATA_ENTRY}").readBytes())
        dir.deleteRecursively()
    }

    @Test fun `a zip of the whole backups folder opens its newest backup`() {
        val days = listOf("2026-10-31", "2026-12-12", "2026-12-13", "2026-11-30").map(LocalDate::parse)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for (d in days) {
                val m = manifest.copy(created = d.toString())
                z.putNextEntry(ZipParameters().apply { fileNameInZip = DailyBackups.path(d) })
                z.write(BackupZip.make(snapshot, m, "0420")); z.closeEntry()
            }
            z.putNextEntry(ZipParameters().apply { fileNameInZip = "Track-it/README.txt" }); z.write("hello".toByteArray()); z.closeEntry()
        }
        val folderZip = out.toByteArray()
        assertTrue(BackupZip.needsPin(folderZip))
        val o = BackupZip.open(folderZip, "0420")
        assertEquals("2026-12-13", o.manifest.created)
        assertEquals("track-it-2026-12-13.zip", o.fileName)
    }

    @Test fun `other files are not backups`() {
        assertEquals(BackupException.Reason.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupZip.open("DATE,PLACE".toByteArray(), null) }.reason)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> z.putNextEntry(ZipParameters().apply { fileNameInZip = "photo.jpg" }); z.write(ByteArray(10)); z.closeEntry() }
        assertEquals(BackupException.Reason.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupZip.open(out.toByteArray(), null) }.reason)
    }

    @Test fun `newer schema is refused`() {
        val z = BackupZip.make(snapshot, manifest.copy(schema = 9), null)
        assertEquals(BackupException.Reason.NEWER_VERSION, assertFailsWith<BackupException> { BackupZip.open(z, null, maxSchema = 4) }.reason)
    }

    @Test fun `a cut off file is damaged or not a backup`() {
        val z = BackupZip.make(snapshot, manifest, "0420")
        val e = assertFailsWith<BackupException> { BackupZip.open(z.copyOf(z.size / 2), "0420") }
        assertTrue(e.reason == BackupException.Reason.DAMAGED || e.reason == BackupException.Reason.NOT_A_BACKUP || e.reason == BackupException.Reason.WRONG_PIN)
    }
}
