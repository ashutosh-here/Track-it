package app.trackit.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Thrown when a backup cannot be opened. [reason] says why in words the user can act on (BK-4, NF-4). */
class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION, WRONG_SECRET, DAMAGED }
}

/** BK-3: the 24-character recovery key, shown once in groups of 4. */
object RecoveryKey {
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun generate(random: SecureRandom = SecureRandom()): String = String(CharArray(24) { ALPHABET[random.nextInt(ALPHABET.length)] })

    fun format(key: String): String = normalize(key).chunked(4).joinToString(" ")

    /** Accepts what the user types: any case, with spaces or dashes between the groups. */
    fun normalize(typed: String): String = typed.uppercase().filter { it.isLetterOrDigit() }

    fun looksValid(typed: String): Boolean = normalize(typed).let { k -> k.length == 24 && k.all { it in ALPHABET } }
}

/**
 * The backup data key (DK) wrapped by the passphrase and by the recovery key (BK-3). Built once at setup and kept on
 * the phone, so nightly backups can write it into each file without asking for anything. Changing the passphrase
 * makes a new envelope with the same DK and the same recovery part (BK-7).
 */
data class KeyEnvelope(
    val iterPass: Int,
    val saltPass: ByteArray,
    val ivPass: ByteArray,
    val ctPass: ByteArray,
    val iterRecovery: Int,
    val saltRecovery: ByteArray,
    val ivRecovery: ByteArray,
    val ctRecovery: ByteArray,
) {
    fun encode(): String = listOf(
        "v1", iterPass.toString(), b64(saltPass), b64(ivPass), b64(ctPass),
        iterRecovery.toString(), b64(saltRecovery), b64(ivRecovery), b64(ctRecovery),
    ).joinToString(".")

    override fun equals(other: Any?) = other is KeyEnvelope && encode() == other.encode()
    override fun hashCode() = encode().hashCode()

    companion object {
        fun decode(s: String): KeyEnvelope {
            val p = s.split(".")
            if (p.size != 9 || p[0] != "v1") throw BackupException(BackupException.Reason.DAMAGED)
            return KeyEnvelope(p[1].toInt(), unb64(p[2]), unb64(p[3]), unb64(p[4]), p[5].toInt(), unb64(p[6]), unb64(p[7]), unb64(p[8]))
        }
    }
}

/** Header fields of a backup file. Bound to the ciphertext as associated data, so any change to it is caught. */
data class BackupHeader(
    val created: String,
    val appVersion: String,
    val schema: Int,
    val envelope: KeyEnvelope,
    val iv: ByteArray,
) {
    fun encode(): ByteArray = Json.obj(
        "created" to created, "appVersion" to appVersion, "schema" to schema.toString(),
        "keys" to envelope.encode(), "iv" to b64(iv),
    ).toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(b: ByteArray): BackupHeader {
            val m = Json.parse(String(b, Charsets.UTF_8))
            return BackupHeader(
                m["created"] ?: "", m["appVersion"] ?: "", m["schema"]?.toIntOrNull() ?: 0,
                KeyEnvelope.decode(m["keys"] ?: throw BackupException(BackupException.Reason.DAMAGED)),
                unb64(m["iv"] ?: throw BackupException(BackupException.Reason.DAMAGED)),
            )
        }
    }
}

/**
 * BK-2, BK-3, BK-4, BK-7. File layout: "TRKB" | version u8 | header length u32 | header JSON | AES-256-GCM ciphertext
 * of the gzipped snapshot, with the header bytes as associated data.
 */
object BackupCrypto {
    const val VERSION: Byte = 1
    const val PASS_ITERATIONS = 600_000
    const val RECOVERY_ITERATIONS = 100_000
    const val MIN_PASSPHRASE = 10
    private val MAGIC = "TRKB".toByteArray(Charsets.US_ASCII)
    private const val TAG_BITS = 128

    fun newDataKey(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(32).also(random::nextBytes)

    fun derive(secret: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, 256)
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    }

    fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray? = null, random: SecureRandom = SecureRandom()): Pair<ByteArray, ByteArray> {
        val iv = ByteArray(12).also(random::nextBytes)
        return iv to sealWith(key, iv, plain, aad)
    }

    private fun sealWith(key: ByteArray, iv: ByteArray, plain: ByteArray, aad: ByteArray?): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(plain)
    }

    fun open(key: ByteArray, iv: ByteArray, ct: ByteArray, aad: ByteArray? = null): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(ct)
    }

    /** Wraps [dk] by the passphrase and the recovery key. */
    fun envelope(
        dk: ByteArray, passphrase: String, recoveryKey: String, random: SecureRandom = SecureRandom(),
        passIterations: Int = PASS_ITERATIONS, recoveryIterations: Int = RECOVERY_ITERATIONS,
    ): KeyEnvelope {
        val sp = ByteArray(16).also(random::nextBytes)
        val sr = ByteArray(16).also(random::nextBytes)
        val (ivp, ctp) = seal(derive(passphrase, sp, passIterations), dk, random = random)
        val (ivr, ctr) = seal(derive(RecoveryKey.normalize(recoveryKey), sr, recoveryIterations), dk, random = random)
        return KeyEnvelope(passIterations, sp, ivp, ctp, recoveryIterations, sr, ivr, ctr)
    }

    /** BK-7: a new passphrase over the same key; the recovery part stays as it was. */
    fun changePassphrase(old: KeyEnvelope, dk: ByteArray, newPassphrase: String, random: SecureRandom = SecureRandom()): KeyEnvelope {
        val sp = ByteArray(16).also(random::nextBytes)
        val (ivp, ctp) = seal(derive(newPassphrase, sp, old.iterPass), dk, random = random)
        return old.copy(saltPass = sp, ivPass = ivp, ctPass = ctp)
    }

    /** Unwraps the data key with either the passphrase or the recovery key. */
    fun unwrap(e: KeyEnvelope, secret: String): ByteArray {
        tryOpen { open(derive(secret, e.saltPass, e.iterPass), e.ivPass, e.ctPass) }?.let { return it }
        if (RecoveryKey.looksValid(secret)) tryOpen { open(derive(RecoveryKey.normalize(secret), e.saltRecovery, e.iterRecovery), e.ivRecovery, e.ctRecovery) }?.let { return it }
        throw BackupException(BackupException.Reason.WRONG_SECRET)
    }

    private inline fun tryOpen(f: () -> ByteArray): ByteArray? = try { f() } catch (_: AEADBadTagException) { null } catch (_: GeneralSecurityException) { null }

    fun encrypt(snapshot: ByteArray, dk: ByteArray, envelope: KeyEnvelope, created: String, appVersion: String, schema: Int, random: SecureRandom = SecureRandom()): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val header = BackupHeader(created, appVersion, schema, envelope, iv).encode()
        val ct = sealWith(dk, iv, gzip(snapshot), header)
        val out = ByteArrayOutputStream()
        out.write(MAGIC); out.write(VERSION.toInt())
        out.write(ByteBuffer.allocate(4).putInt(header.size).array())
        out.write(header); out.write(ct)
        return out.toByteArray()
    }

    /** Reads the header without any secret: tells a backup from another file, and shows when it was made. */
    fun header(file: ByteArray): Pair<BackupHeader, Int> {
        if (file.size < 9 || !file.copyOfRange(0, 4).contentEquals(MAGIC)) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        if (file[4] > VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
        val len = ByteBuffer.wrap(file, 5, 4).int
        if (len <= 0 || 9 + len > file.size) throw BackupException(BackupException.Reason.DAMAGED)
        val h = try { BackupHeader.decode(file.copyOfRange(9, 9 + len)) } catch (e: BackupException) { throw e } catch (e: Exception) { throw BackupException(BackupException.Reason.DAMAGED, e) }
        return h to 9 + len
    }

    /** BK-4: opens a backup with the passphrase or the recovery key. A wrong secret throws and changes nothing. */
    fun decrypt(file: ByteArray, secret: String): Opened {
        val (h, start) = header(file)
        val dk = unwrap(h.envelope, secret)
        return Opened(h, dk, decryptWith(file, dk))
    }

    fun decryptWith(file: ByteArray, dk: ByteArray): ByteArray {
        val (h, start) = header(file)
        val plain = try { open(dk, h.iv, file.copyOfRange(start, file.size), file.copyOfRange(9, start)) } catch (e: GeneralSecurityException) {
            throw BackupException(BackupException.Reason.DAMAGED, e)
        }
        return try { gunzip(plain) } catch (e: Exception) { throw BackupException(BackupException.Reason.DAMAGED, e) }
    }

    class Opened(val header: BackupHeader, val dataKey: ByteArray, val snapshot: ByteArray)

    fun gzip(b: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
}

/** BK-1, BK-5: names, timing and which old backups to delete. */
object BackupPlan {
    private val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

    fun fileName(at: LocalDateTime) = "trackit-${at.format(stamp)}.tib"

    fun timeOf(name: String): LocalDateTime? = Regex("""trackit-(\d{8}-\d{4})\.tib""").matchEntire(name)?.groupValues?.get(1)
        ?.let { runCatching { LocalDateTime.parse(it, stamp) }.getOrNull() }

    /** The wait from [now] until the next [at] (today if still ahead, else tomorrow). */
    fun delayUntil(now: LocalDateTime, at: LocalTime): Duration {
        var next = now.toLocalDate().atTime(at)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** Keeps the newest [nightly] backups and the newest of each month; returns the names to delete. Unknown names are left alone. */
    fun toDelete(names: List<String>, nightly: Int = 7): List<String> {
        val dated = names.mapNotNull { n -> timeOf(n)?.let { n to it } }.sortedByDescending { it.second }
        val keep = dated.take(nightly).map { it.first }.toMutableSet()
        dated.groupBy { YearMonth.from(it.second) }.values.forEach { keep += it.first().first }
        return dated.map { it.first }.filter { it !in keep }
    }
}

private fun b64(b: ByteArray): String = Base64.getEncoder().withoutPadding().encodeToString(b)
private fun unb64(s: String): ByteArray = try { Base64.getDecoder().decode(s) } catch (e: IllegalArgumentException) { throw BackupException(BackupException.Reason.DAMAGED, e) }

/** A flat JSON object of string values: enough for the backup header, with no library. */
internal object Json {
    fun obj(vararg kv: Pair<String, String>): String = kv.joinToString(",", "{", "}") { (k, v) -> "${q(k)}:${q(v)}" }

    private fun q(s: String) = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    fun parse(s: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = s.indexOf('{').takeIf { it >= 0 } ?: throw BackupException(BackupException.Reason.DAMAGED)
        i++
        fun skip() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun str(): String {
            skip(); if (i >= s.length || s[i] != '"') throw BackupException(BackupException.Reason.DAMAGED); i++
            val b = StringBuilder()
            while (i < s.length && s[i] != '"') {
                if (s[i] == '\\' && i + 1 < s.length) {
                    i++
                    when (val e = s[i]) {
                        'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                        'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                        else -> b.append(e)
                    }
                } else b.append(s[i])
                i++
            }
            if (i >= s.length) throw BackupException(BackupException.Reason.DAMAGED)
            i++
            return b.toString()
        }
        skip()
        if (i < s.length && s[i] == '}') return out
        while (true) {
            val k = str(); skip()
            if (i >= s.length || s[i] != ':') throw BackupException(BackupException.Reason.DAMAGED); i++
            out[k] = str(); skip()
            if (i < s.length && s[i] == ',') { i++; continue }
            if (i < s.length && s[i] == '}') return out
            throw BackupException(BackupException.Reason.DAMAGED)
        }
    }
}
