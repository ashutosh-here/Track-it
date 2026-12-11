package app.trackit.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.trackit.core.backup.KeyEnvelope
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets with a key that never leaves the phone. */
interface Sealer {
    fun seal(plain: ByteArray): ByteArray
    fun open(sealed: ByteArray): ByteArray
}

/** SC-1, BK-3: an AES-256-GCM key in the Android Keystore, with no user authentication so background work can use it. */
class KeystoreSealer(private val alias: String) : Sealer {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return g.generateKey()
    }

    override fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, 12))
        return c.doFinal(sealed, 12, sealed.size - 12)
    }
}

/** For JVM tests only, where there is no Android Keystore. */
class PlainSealer : Sealer {
    override fun seal(plain: ByteArray) = plain.copyOf()
    override fun open(sealed: ByteArray) = sealed.copyOf()
}

/**
 * Keeps the database key and the backup key on this phone, each sealed by its own Keystore key (SC-1, BK-3).
 * The prefs file is excluded from Android's own backups, so the sealed keys never leave the phone.
 */
class KeyVault(context: Context, private val dbSealer: Sealer, private val backupSealer: Sealer) {
    private val prefs = context.getSharedPreferences("trackit_vault", Context.MODE_PRIVATE)

    private fun put(k: String, v: ByteArray) = prefs.edit().putString(k, Base64.encodeToString(v, Base64.NO_WRAP)).commit()
    private fun get(k: String): ByteArray? = prefs.getString(k, null)?.let { Base64.decode(it, Base64.NO_WRAP) }

    /** SQLCipher passphrase: 64 hex characters from 32 random bytes, made on first run. */
    @Synchronized fun dbKey(): String {
        get("db")?.let { return String(dbSealer.open(it), Charsets.US_ASCII) }
        val b = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val hex = b.joinToString("") { "%02x".format(it) }
        put("db", dbSealer.seal(hex.toByteArray(Charsets.US_ASCII)))
        return hex
    }

    val hasBackupKey: Boolean get() = prefs.contains("backup_dk") && prefs.contains("backup_env")

    fun backupKey(): ByteArray? = get("backup_dk")?.let(backupSealer::open)

    fun envelope(): KeyEnvelope? = prefs.getString("backup_env", null)?.let { runCatching { KeyEnvelope.decode(it) }.getOrNull() }

    fun storeBackupKey(dk: ByteArray, envelope: KeyEnvelope) {
        put("backup_dk", backupSealer.seal(dk))
        prefs.edit().putString("backup_env", envelope.encode()).commit()
    }

    fun storeEnvelope(envelope: KeyEnvelope) { prefs.edit().putString("backup_env", envelope.encode()).commit() }
}
