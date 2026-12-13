package app.trackit.core.backup

import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.inputstream.ZipInputStream
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionLevel
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION, NEEDS_PIN, WRONG_PIN, DAMAGED }
}

/** What a backup holds, read back. [snapshot] is the database as JSON (DbSnapshot); [manifest] says what is in it. */
class OpenedBackup(val snapshot: ByteArray, val manifest: Manifest, val fileName: String?)

/** R5-4: written next to the data inside every zip, so a person (or 7-Zip) can see what a file holds. */
data class Manifest(
    val app: String,
    val version: String,
    val schema: Int,
    val created: String,
    val counts: Map<String, Int>,
) {
    fun json(): String = buildString {
        fun q(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        append("{\n  \"app\": ").append(q(app)).append(",\n  \"version\": ").append(q(version))
        append(",\n  \"schema\": ").append(schema).append(",\n  \"created\": ").append(q(created)).append(",\n  \"counts\": {")
        counts.entries.sortedBy { it.key }.forEachIndexed { i, (k, v) -> append(if (i == 0) "\n    " else ",\n    ").append(q(k)).append(": ").append(v) }
        append("\n  }\n}\n")
    }

    companion object {
        private fun str(text: String, key: String) = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(text)?.groupValues?.get(1)?.replace("\\\"", "\"")?.replace("\\\\", "\\")
        private fun int(text: String, key: String) = Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(text)?.groupValues?.get(1)?.toInt()

        fun parse(text: String): Manifest {
            val app = str(text, "app") ?: error("no app")
            val block = text.substringAfter("\"counts\"", "").substringAfter('{', "").substringBefore('}')
            val counts = Regex("\"([^\"]+)\"\\s*:\\s*(\\d+)").findAll(block).associate { it.groupValues[1] to it.groupValues[2].toInt() }
            return Manifest(app, str(text, "version") ?: "", int(text, "schema") ?: 0, str(text, "created") ?: "", counts)
        }
    }
}

/**
 * R5-4..R5-6: one backup is a plain zip with two files, the data and a manifest. A phone-folder backup is locked with
 * the 4-digit PIN using AES-256 zip encryption, so 7-Zip or WinRAR opens it with the same PIN. A Drive backup has no PIN.
 * [open] also takes a zip of the whole backups folder (as a file manager makes it) and opens the newest backup inside.
 */
object BackupZip {
    const val APP = "Track-it"

    fun make(snapshot: ByteArray, manifest: Manifest, pin: String?): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, pin?.toCharArray()).use { z ->
            fun entry(name: String, bytes: ByteArray) {
                val p = ZipParameters().apply {
                    fileNameInZip = name
                    compressionLevel = CompressionLevel.NORMAL
                    if (pin != null) { isEncryptFiles = true; encryptionMethod = EncryptionMethod.AES; aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256 }
                }
                z.putNextEntry(p); z.write(bytes); z.closeEntry()
            }
            entry(DailyBackups.MANIFEST_ENTRY, manifest.json().toByteArray())
            entry(DailyBackups.DATA_ENTRY, snapshot)
        }
        return out.toByteArray()
    }

    /** True when the file needs the PIN to open: a locked backup, or a folder zip whose newest backup is locked. */
    fun needsPin(bytes: ByteArray): Boolean = try { open(bytes, null); false } catch (e: BackupException) { e.reason == BackupException.Reason.NEEDS_PIN }

    fun open(bytes: ByteArray, pin: String?, maxSchema: Int = Int.MAX_VALUE): OpenedBackup {
        if (bytes.size < 4 || bytes[0] != 'P'.code.toByte() || bytes[1] != 'K'.code.toByte()) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        val entries = read(bytes, pin)
        val data = entries[DailyBackups.DATA_ENTRY]
        val opened = if (data != null) {
            val m = entries[DailyBackups.MANIFEST_ENTRY]?.let { runCatching { Manifest.parse(String(it)) }.getOrNull() }
                ?: throw BackupException(BackupException.Reason.DAMAGED)
            if (m.app != APP) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
            OpenedBackup(data, m, null)
        } else {
            // A zip of the backups folder: open the newest daily backup in it.
            val inner = entries.keys.mapNotNull { k -> DailyBackups.dayOf(k)?.let { k to it } }.maxByOrNull { it.second }
                ?: throw BackupException(BackupException.Reason.NOT_A_BACKUP)
            open(entries.getValue(inner.first), pin, maxSchema).let { OpenedBackup(it.snapshot, it.manifest, inner.first.substringAfterLast('/')) }
        }
        if (opened.manifest.schema > maxSchema) throw BackupException(BackupException.Reason.NEWER_VERSION)
        return opened
    }

    /** All files in the zip. Locked entries are read only with the PIN; other entries never need it. */
    private fun read(bytes: ByteArray, pin: String?): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(ByteArrayInputStream(bytes), pin?.toCharArray()).use { z ->
                while (true) {
                    val h = z.nextEntry ?: break
                    if (h.isDirectory) continue
                    if (h.isEncrypted && pin == null) throw BackupException(BackupException.Reason.NEEDS_PIN)
                    out[h.fileName] = z.readBytes()
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: ZipException) {
            throw when {
                pin == null && (e.type == ZipException.Type.WRONG_PASSWORD || (e.message ?: "").contains("password", ignoreCase = true)) ->
                    BackupException(BackupException.Reason.NEEDS_PIN, e)
                e.type == ZipException.Type.WRONG_PASSWORD -> BackupException(BackupException.Reason.WRONG_PIN, e)
                else -> BackupException(if (out.isEmpty()) BackupException.Reason.NOT_A_BACKUP else BackupException.Reason.DAMAGED, e)
            }
        } catch (e: IOException) {
            throw BackupException(BackupException.Reason.DAMAGED, e)
        }
        return out
    }
}
