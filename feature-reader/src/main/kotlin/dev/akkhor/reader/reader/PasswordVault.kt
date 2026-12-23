package dev.akkhor.reader.reader

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import dev.akkhor.reader.data.db.PasswordDao
import dev.akkhor.reader.data.db.PasswordEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Remembered PDF passwords (X10): each sealed with one AES key that the
 * Android Keystore keeps and never hands out, and stored by the file's
 * fingerprint. Copied to another phone, the stored bytes open nothing.
 */
internal class PasswordVault(private val dao: PasswordDao) {
    /** The password kept for [fingerprint]; null when there is none, or the Keystore cannot open it any more. */
    suspend fun find(fingerprint: String): String? = keystore {
        val kept = dao.get(fingerprint) ?: return@keystore null
        try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, kept.iv))
            String(cipher.doFinal(kept.data), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            // A reset keystore: the password is asked for again.
            dao.delete(fingerprint)
            null
        }
    }

    suspend fun keep(fingerprint: String, password: String) {
        keystore {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val data = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
            dao.put(PasswordEntity(fingerprint, cipher.iv, data))
        }
    }

    /**
     * Keystore calls go to another process and take their time, so never
     * on the main thread. Phones differ in what they throw when it fails:
     * whatever it is, there is then no kept password, and reading goes on.
     */
    private suspend fun <T> keystore(work: suspend () -> T?): T? = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AkkhorReader", "keystore: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val ALIAS = "akkhor.book.passwords"
        const val CIPHER = "AES/GCM/NoPadding"
    }
}
