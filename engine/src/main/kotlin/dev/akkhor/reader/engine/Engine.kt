package dev.akkhor.reader.engine

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import dev.akkhor.Native
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The engine as a whole: start-up, fonts, reading colours, opening books,
 * files looked at without opening them, and string helpers. Calls that
 * can take time are suspend functions that run off the main thread.
 * Failures throw [EngineError].
 */
object Engine {
    /** The interface version the copied `Native.kt` was written for. */
    const val API_VERSION: Int = Native.API_VERSION

    @Volatile
    private var started = false

    /**
     * Loads the library and prepares it once per process: checks the
     * interface version, sets the cache folder, registers [fonts] and
     * [standardFonts] (only files that exist). Later calls do nothing.
     * Throws [EngineUnavailable] when the library is missing or its
     * interface version differs.
     */
    suspend fun start(
        cacheDir: File,
        fonts: List<ScriptFont> = SystemFonts.scripts(),
        standardFonts: List<StandardFont> = SystemFonts.standard(),
    ) = withContext(Dispatchers.IO) {
        synchronized(this@Engine) {
            if (started) return@withContext
            val found = try {
                Native.apiVersion()
            } catch (e: LinkageError) {
                throw EngineUnavailable("The engine library did not load", e)
            } catch (e: ExceptionInInitializerError) {
                throw EngineUnavailable("The engine library did not load", e)
            }
            if (found != API_VERSION) {
                throw EngineUnavailable("Engine interface $found, the app was built for $API_VERSION")
            }
            cacheDir.mkdirs()
            // False only when a folder is already set or cannot be made:
            // the engine then rebuilds its font tables each start.
            Native.setCacheDir(cacheDir.path)
            fonts.forEach { if (File(it.path).isFile) Native.registerFont(it.script, it.path) }
            standardFonts.forEach { if (File(it.path).isFile) Native.registerStandardFont(it.name, it.path) }
            started = true
        }
    }

    /** The library's interface version; [start] refuses a mismatch. */
    fun apiVersion(): Int = Native.apiVersion()

    /** The engine's version and commit, for About (T07): "0.1.0 (abc1234)". */
    fun version(): String = Native.version() ?: "unknown"

    /** A font for a script ("Latn", "Beng", "Deva", ...). Register before opening books. */
    suspend fun registerFont(script: String, path: String) = withContext(Dispatchers.IO) {
        Native.registerFont(script, path)
    }

    /**
     * A font of a named [family] for one [script], for the reader's font
     * menu ([LayoutOptions.font]). Scripts the family lacks use the
     * [registerFont] fonts. Register before the first layout.
     */
    suspend fun registerFontFamily(family: String, script: String, path: String) = withContext(Dispatchers.IO) {
        Native.registerFontFamily(family, script, path)
    }

    /** One of the 14 standard PDF fonts ("Helvetica", "Times-Roman", ...). */
    suspend fun registerStandardFont(name: String, path: String) = withContext(Dispatchers.IO) {
        Native.registerStandardFont(name, path)
    }

    /**
     * The app's reading colours (ARGB) for theme [code], 16 to 63: page,
     * text and links. Render calls then take that code. Built in: 0 paper,
     * 1 sepia, 2 dusk, 3 night, 4 original.
     */
    suspend fun setThemeColors(code: Int, background: Int, text: Int, link: Int) = withContext(Dispatchers.IO) {
        if (Native.setThemeColors(code, background, text, link) != 0) throw failure("setThemeColors")
    }

    // --- opening books -------------------------------------------------

    /**
     * Opens a book file. [password] is for PDFs with a user password: a
     * book that needs one fails with [EngineError.PasswordNeeded], a wrong
     * one with [EngineError.WrongPassword].
     */
    suspend fun open(path: String, password: String? = null): Book = withContext(Dispatchers.IO) {
        val handle = Native.openPath(path, password)
        if (handle == 0L) throw failure("openPath")
        Book(handle, bookDispatcher())
    }

    /**
     * Opens a book from a file descriptor (a content URI); [name] is the
     * display name. The engine duplicates the descriptor, so the caller
     * may close its own.
     */
    suspend fun open(fd: ParcelFileDescriptor, name: String?, password: String? = null): Book =
        withContext(Dispatchers.IO) {
            val handle = Native.openFd(fd.fd, name, password)
            if (handle == 0L) throw failure("openFd")
            Book(handle, bookDispatcher())
        }

    // --- files looked at, not opened ------------------------------------

    /** What a file is without opening the book (library scan, X01, X02, X03, X10). */
    suspend fun peek(path: String): PeekInfo = withContext(Dispatchers.IO) {
        EngineJson.peek(Native.peek(path) ?: throw failure("peek"))
    }

    /** [peek] for a descriptor; [name] (the display name) helps recognise KFX, Topaz, CBR and CB7. */
    suspend fun peek(fd: ParcelFileDescriptor, name: String?): PeekInfo = withContext(Dispatchers.IO) {
        EngineJson.peek(Native.peekFd(fd.fd, name) ?: throw failure("peekFd"))
    }

    /**
     * Draws the cover of a book that may not open (DRM, password) fitted
     * into [bitmap]; null when there is none to draw.
     */
    suspend fun renderPeekCover(path: String, bitmap: Bitmap): DrawnSize? = withContext(Dispatchers.IO) {
        val packed = Native.renderPeekCover(path, bitmap)
        if (packed < 0L) throw failure("renderPeekCover")
        DrawnSize.unpack(packed)
    }

    /** 16 hex digits naming the file's content: relink (X04), duplicates (X06), changes (X11). */
    suspend fun fingerprint(path: String): String = withContext(Dispatchers.IO) {
        Native.fingerprint(path) ?: throw failure("fingerprint")
    }

    /** [fingerprint] of a descriptor; its read position is left alone. */
    suspend fun fingerprint(fd: ParcelFileDescriptor): String = withContext(Dispatchers.IO) {
        Native.fingerprintFd(fd.fd) ?: throw failure("fingerprintFd")
    }

    // --- strings ---------------------------------------------------------

    /** The UTF-16 offset in [text] of UTF-8 byte offset [utf8]. */
    fun utf16Offset(text: String, utf8: Int): Int {
        val r = Native.utf16Offset(text, utf8)
        if (r < 0) throw failure("utf16Offset")
        return r
    }

    /** The UTF-8 byte offset in [text] of UTF-16 offset [utf16]. */
    fun utf8Offset(text: String, utf16: Int): Int {
        val r = Native.utf8Offset(text, utf16)
        if (r < 0) throw failure("utf8Offset")
        return r
    }

    /**
     * The locator [utf16] units into [text], which starts at locator
     * [start]: the word being read aloud.
     */
    fun locatorInText(start: String, text: String, utf16: Int): String =
        Native.locatorInText(start, text, utf16) ?: throw failure("locatorInText")

    /** Calls on one book queue on one thread at a time, in order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun bookDispatcher(): CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
}

/** The engine library is missing, failed to load, or has another interface version. */
class EngineUnavailable(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** The error of the last failed call on this thread. Read it right after the call. */
internal fun failure(call: String): EngineError =
    EngineError.of(Native.lastErrorKind(), Native.lastError(), call)

/** A font file for one script. */
data class ScriptFont(val script: String, val path: String)

/** A file for one of the 14 standard PDF fonts. */
data class StandardFont(val name: String, val path: String)

/**
 * The phone's own fonts. Paths differ between Android versions, so each
 * script lists candidates and the first that exists is used.
 */
object SystemFonts {
    private const val DIR = "/system/fonts/"

    private val scriptCandidates = linkedMapOf(
        "Latn" to listOf("NotoSerif-Regular.ttf", "Roboto-Regular.ttf"),
        "Beng" to listOf(
            "NotoSerifBengali-Regular.ttf", "NotoSerifBengali-VF.ttf",
            "NotoSansBengali-Regular.ttf", "NotoSansBengali-VF.ttf",
        ),
        "Deva" to listOf(
            "NotoSerifDevanagari-Regular.ttf", "NotoSerifDevanagari-VF.ttf",
            "NotoSansDevanagari-Regular.otf", "NotoSansDevanagari-VF.ttf",
        ),
    )

    private val standardCandidates = linkedMapOf(
        "Helvetica" to listOf("Roboto-Regular.ttf"),
        "Times-Roman" to listOf("NotoSerif-Regular.ttf"),
        "Courier" to listOf("CutiveMono.ttf", "DroidSansMono.ttf"),
    )

    fun scripts(): List<ScriptFont> =
        scriptCandidates.mapNotNull { (script, files) -> firstExisting(files)?.let { ScriptFont(script, it) } }

    fun standard(): List<StandardFont> =
        standardCandidates.mapNotNull { (name, files) -> firstExisting(files)?.let { StandardFont(name, it) } }

    private fun firstExisting(files: List<String>): String? =
        files.map { DIR + it }.firstOrNull { File(it).isFile }
}
