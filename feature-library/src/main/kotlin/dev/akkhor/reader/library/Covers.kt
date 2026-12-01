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

/** The cover [name] under files/covers, decoded once; null while it decodes or when there is none. */
@Composable
internal fun rememberCover(name: String?): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState(initialValue = name?.let { CoverCache.get(it) }, name) {
        if (name.isNullOrEmpty() || value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            val file = Covers.file(context, name)
            if (!file.isFile) return@withContext null
            BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.also { CoverCache.put(name, it) }
        }
    }
}
