package dev.akkhor.reader.reader

import android.content.Context
import androidx.lifecycle.ViewModel

/** Keeps the open book while a rotation makes a new activity; closes it when the activity is gone for good. */
internal class ReaderHolder : ViewModel() {
    private var session: ReaderSession? = null

    fun session(context: Context, bookId: Long, dark: Boolean): ReaderSession {
        val now = session
        if (now != null && now.bookId == bookId && !now.closed) return now
        now?.close()
        return ReaderSession(context, bookId, dark).also { session = it }
    }

    fun close() {
        session?.close()
        session = null
    }

    override fun onCleared() = close()
}
