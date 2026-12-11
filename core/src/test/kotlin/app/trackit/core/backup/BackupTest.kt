package app.trackit.core.backup

import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** BK-2..BK-5, BK-7, NF-4. Low iteration counts keep the tests fast; the app uses the full counts. */
class BackupTest {
    private val rnd = SecureRandom()
    private val pass = "sample river lantern"
    private val recovery = RecoveryKey.generate(rnd)
    private val dk = BackupCrypto.newDataKey(rnd)
    private val env = BackupCrypto.envelope(dk, pass, recovery, rnd, passIterations = 1_000, recoveryIterations = 1_000)
    private val snapshot = """{"txn":[{"id":1,"payee":"Sample cafe","amountPaise":24000}]}""".toByteArray()
    private fun file(e: KeyEnvelope = env) = BackupCrypto.encrypt(snapshot, dk, e, "2026-12-12T02:00", "0.1", 3, rnd)

    @Test fun roundTripWithPassphrase() {
        val o = BackupCrypto.decrypt(file(), pass)
        assertContentEquals(snapshot, o.snapshot)
        assertEquals(3, o.header.schema)
        assertContentEquals(dk, o.dataKey)
    }

    @Test fun roundTripWithRecoveryKeyTypedLoosely() {
        val typed = RecoveryKey.format(recovery).lowercase().replace(" ", "-")
        assertContentEquals(snapshot, BackupCrypto.decrypt(file(), typed).snapshot)
    }

    @Test fun wrongPassphraseIsAClearError() {
        val e = assertFailsWith<BackupException> { BackupCrypto.decrypt(file(), "sample river lanterns") }
        assertEquals(BackupException.Reason.WRONG_SECRET, e.reason)
    }

    @Test fun ciphertextIsNotPlain() {
        val f = file()
        assertTrue(String(f, Charsets.ISO_8859_1).indexOf("Sample cafe") < 0)
    }

    @Test fun tamperedHeaderOrBodyIsCaught() {
        val f = file()
        val (_, start) = BackupCrypto.header(f)
        val body = f.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }
        assertEquals(BackupException.Reason.DAMAGED, assertFailsWith<BackupException> { BackupCrypto.decrypt(body, pass) }.reason)
        val head = f.copyOf()
        val at = String(head, Charsets.ISO_8859_1).indexOf("0.1")
        head[at] = '9'.code.toByte()
        assertTrue(at in 9 until start)
        assertEquals(BackupException.Reason.DAMAGED, assertFailsWith<BackupException> { BackupCrypto.decrypt(head, pass) }.reason)
    }

    @Test fun otherFilesAreNotBackups() {
        assertEquals(BackupException.Reason.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupCrypto.decrypt("DATE,TIME,PLACE".toByteArray(), pass) }.reason)
        assertEquals(BackupException.Reason.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupCrypto.decrypt(ByteArray(0), pass) }.reason)
        val truncated = file().copyOf(20)
        assertEquals(BackupException.Reason.DAMAGED, assertFailsWith<BackupException> { BackupCrypto.decrypt(truncated, pass) }.reason)
    }

    @Test fun newerFormatIsNamed() {
        val f = file().also { it[4] = 9 }
        assertEquals(BackupException.Reason.NEWER_VERSION, assertFailsWith<BackupException> { BackupCrypto.decrypt(f, pass) }.reason)
    }

    @Test fun changingThePassphraseKeepsOldFilesReadable() {
        val old = file()
        val env2 = BackupCrypto.changePassphrase(env, dk, "new sample passphrase", rnd)
        val new = file(env2)
        assertContentEquals(snapshot, BackupCrypto.decrypt(new, "new sample passphrase").snapshot)
        assertContentEquals(snapshot, BackupCrypto.decrypt(old, pass).snapshot)
        assertContentEquals(snapshot, BackupCrypto.decrypt(new, recovery).snapshot)
        assertFailsWith<BackupException> { BackupCrypto.decrypt(new, pass) }
    }

    @Test fun envelopeSurvivesEncoding() = assertEquals(env, KeyEnvelope.decode(env.encode()))

    @Test fun recoveryKeyShape() {
        val k = RecoveryKey.generate(rnd)
        assertEquals(24, k.length)
        assertTrue(RecoveryKey.looksValid(RecoveryKey.format(k)))
        assertEquals(6, RecoveryKey.format(k).split(" ").size)
    }

    @Test fun keepsSevenNightlyAndOnePerMonth() {
        val names = (0L until 40L).map { BackupPlan.fileName(LocalDateTime.of(2026, 12, 11, 2, 0).minusDays(it)) } + "notes.txt"
        val gone = BackupPlan.toDelete(names)
        val kept = names.filter { it !in gone && it != "notes.txt" }
        assertEquals(7 + 1, kept.size) // 7 nights in December plus the newest of November
        assertTrue("notes.txt" !in gone)
        assertTrue(BackupPlan.fileName(LocalDateTime.of(2026, 11, 30, 2, 0)) in kept)
        assertTrue(BackupPlan.fileName(LocalDateTime.of(2026, 11, 2, 2, 0)) in gone)
    }

    @Test fun nextRunTime() {
        assertEquals(Duration.ofHours(3), BackupPlan.delayUntil(LocalDateTime.of(2026, 12, 11, 23, 0), LocalTime.of(2, 0)))
        assertEquals(Duration.ofHours(24), BackupPlan.delayUntil(LocalDateTime.of(2026, 12, 11, 2, 0), LocalTime.of(2, 0)))
    }
}
