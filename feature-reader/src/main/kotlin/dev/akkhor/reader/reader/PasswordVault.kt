package dev.akkhor.reader.reader

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.akkhor.reader.data.db.PasswordDao
import dev.akkhor.reader.data.db.PasswordEntity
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
    /** The password kept for [fingerprint]; null when there is none, or its key is gone. */
    suspend fun find(fingerprint: String): String? {
        val kept = dao.get(fingerprint) ?: return null
        return try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, kept.iv))
            String(cipher.doFinal(kept.data), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            // A restored backup or a reset keystore: the password is asked for again.
            dao.delete(fingerprint)
            null
        }
    }

    suspend fun keep(fingerprint: String, password: String) {
        try {
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val data = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
            dao.put(PasswordEntity(fingerprint, cipher.iv, data))
        } catch (_: GeneralSecurityException) {
            // Not kept; the book is open all the same.
        }
    }

    suspend fun forget(fingerprint: String) = dao.delete(fingerprint)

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
