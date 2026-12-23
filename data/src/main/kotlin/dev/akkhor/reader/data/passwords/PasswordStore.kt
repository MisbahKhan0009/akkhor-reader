package dev.akkhor.reader.data.passwords

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A PDF password sealed with a key that never leaves the Android Keystore. */
class SealedPassword(val iv: ByteArray, val data: ByteArray)

/**
 * PDF passwords the user asked to keep (X10), by the file's content, so
 * one survives a move. They live in a file of their own, `passwords.xml`,
 * which the app's backup rules leave out: a copy elsewhere could not be
 * opened anyway, as its key stays on this phone.
 */
class PasswordStore(context: Context) {
    private val app = context.applicationContext
    private val prefs by lazy { app.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

    suspend fun get(fingerprint: String): SealedPassword? = withContext(Dispatchers.IO) {
        val parts = prefs.getString(fingerprint, null)?.split(':') ?: return@withContext null
        if (parts.size != 2) return@withContext null
        runCatching { SealedPassword(Base64.decode(parts[0], Base64.NO_WRAP), Base64.decode(parts[1], Base64.NO_WRAP)) }.getOrNull()
    }

    suspend fun put(fingerprint: String, password: SealedPassword) {
        withContext(Dispatchers.IO) {
            val text = Base64.encodeToString(password.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(password.data, Base64.NO_WRAP)
            prefs.edit().putString(fingerprint, text).commit()
        }
    }

    suspend fun delete(fingerprint: String) {
        withContext(Dispatchers.IO) { prefs.edit().remove(fingerprint).commit() }
    }

    companion object {
        /** Named in the backup rules (app/src/main/res/xml). */
        const val FILE = "passwords"
    }
}
