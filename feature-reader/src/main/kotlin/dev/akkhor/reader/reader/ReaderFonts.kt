package dev.akkhor.reader.reader

import androidx.compose.ui.graphics.toArgb
import dev.akkhor.reader.design.ReadingThemes
import dev.akkhor.reader.engine.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What the engine must know before the first layout: the Sans choice of
 * S05, from the phone's own fonts (Serif is what the engine starts with),
 * and the four reading themes with their link colours under the app's
 * codes 16 to 19. Once per process.
 */
internal object ReaderFonts {
    const val SANS = "Akkhor Sans"

    /** Added to a theme's own engine code. */
    const val THEMES = 16

    private const val DIR = "/system/fonts/"
    private val sans = mapOf(
        "Latn" to listOf("Roboto-Regular.ttf", "RobotoStatic-Regular.ttf", "NotoSans-Regular.ttf"),
        "Beng" to listOf("NotoSansBengali-Regular.ttf", "NotoSansBengali-VF.ttf"),
        "Deva" to listOf("NotoSansDevanagari-Regular.otf", "NotoSansDevanagari-VF.ttf", "NotoSansDevanagari-Regular.ttf"),
    )
    private val once = Mutex()
    private var done = false

    suspend fun register() = once.withLock {
        if (done) return@withLock
        try {
            val found = withContext(Dispatchers.IO) {
                sans.mapNotNull { (script, files) -> files.map { DIR + it }.firstOrNull { File(it).isFile }?.let { script to it } }
            }
            for ((script, path) in found) Engine.registerFontFamily(SANS, script, path)
            for (t in ReadingThemes.all) {
                Engine.setThemeColors(THEMES + t.engineCode, t.page.toArgb(), t.ink.toArgb(), t.link.toArgb())
            }
            done = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Opening the book says what is wrong with the engine.
        }
    }
}
