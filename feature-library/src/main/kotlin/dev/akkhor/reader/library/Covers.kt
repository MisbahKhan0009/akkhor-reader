package dev.akkhor.reader.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import dev.akkhor.reader.data.covers.Covers
import dev.akkhor.reader.data.covers.PlaceholderCover
import dev.akkhor.reader.data.db.BookEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decoded covers, an LRU sized to an eighth of the heap. Covers decode
 * off the main thread; a card shows its skeleton until then (X07).
 */
internal object CoverCache {
    private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4) / 1024
    }

    fun get(name: String): ImageBitmap? = cache.get(name)

    fun put(name: String, bitmap: ImageBitmap) {
        cache.put(name, bitmap)
    }
}

/**
 * The cover of [book], decoded once; null while it decodes, or before the
 * first scan of the book made one. A book without a cover gets the one
 * the app draws; [card] is its form for a Library card.
 */
@Composable
internal fun rememberCover(book: BookEntity, card: Boolean = false): State<ImageBitmap?> {
    val context = LocalContext.current
    val file = book.coverFile
    val title = book.displayTitle
    val author = book.authorList.firstOrNull()
    val key = when (file) {
        null -> null
        Covers.NONE -> listOf("drawn", card, book.format, author, title).joinToString("/")
        else -> file
    }
    return produceState(initialValue = key?.let { CoverCache.get(it) }, key) {
        // Another cover than the last one: what the cache has, else nothing until it is there.
        value = key?.let { CoverCache.get(it) }
        if (key == null || file == null || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val made = if (file == Covers.NONE) {
                PlaceholderCover.draw(title, author, book.format, card)
            } else {
                Covers.file(context, file).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }
            }
            made?.asImageBitmap()?.also { CoverCache.put(key, it) }
        }
    }
}
