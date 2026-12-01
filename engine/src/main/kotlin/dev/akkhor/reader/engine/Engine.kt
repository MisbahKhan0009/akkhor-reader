package dev.akkhor.reader.engine

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import dev.akkhor.Native
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The engine as a whole: start-up, fonts, reading colours, opening books,
 * files looked at without opening them, and string helpers. Calls that
 * can take time are suspend functions that run off the main thread.
 * Every suspend call first waits for the one start ([begin]), so nothing
 * opens or peeks a book before the phone's fonts are registered.
 * Failures throw [EngineError].
 */
object Engine {
    /** The interface version the copied `Native.kt` was written for. */
    const val API_VERSION: Int = Native.API_VERSION

    /** The one start of the engine in this process. Every entry point below waits for it. */
    private val gate = StartGate()

    /**
     * Begins the start once per process and returns at once: loads the
     * library, checks the interface version, sets the cache folder, then
     * registers [fonts] and [standardFonts] (only files that exist), in
     * that order. Later calls return the first start. Call it from
     * `Application.onCreate`, before any screen or worker uses the engine.
     * The start fails with [EngineUnavailable] when the library is
     * missing or its interface version differs; every call below then
     * throws that error.
     */
    fun begin(
        cacheDir: File,
        fonts: () -> List<ScriptFont> = { SystemFonts.scripts() },
        standardFonts: () -> List<StandardFont> = { SystemFonts.standard() },
    ): Deferred<Unit> = gate.begin { withContext(Dispatchers.IO) { startNow(cacheDir, fonts(), standardFonts()) } }

    /** [begin], then waits for the start to finish. */
    suspend fun start(
        cacheDir: File,
        fonts: () -> List<ScriptFont> = { SystemFonts.scripts() },
        standardFonts: () -> List<StandardFont> = { SystemFonts.standard() },
    ) {
        begin(cacheDir, fonts, standardFonts).await()
    }

    /** Waits for the start; throws [EngineUnavailable] if it failed. */
    suspend fun awaitStarted() = gate.await()

    /** True once the start finished without an error. */
    val isStarted: Boolean get() = gate.isReady

    private fun startNow(cacheDir: File, fonts: List<ScriptFont>, standardFonts: List<StandardFont>) {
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
        // False only when a folder is already set or cannot be made: the
        // engine then rebuilds its font tables each start.
        Native.setCacheDir(cacheDir.path)
        fonts.forEach { if (File(it.path).isFile) Native.registerFont(it.script, it.path) }
        standardFonts.forEach { if (File(it.path).isFile) Native.registerStandardFont(it.name, it.path) }
    }

    /** Waits for the start, then runs [block] on the IO threads; odd JSON becomes [EngineError.Internal]. */
    private suspend inline fun <T> io(crossinline block: () -> T): T {
        gate.await()
        return withContext(Dispatchers.IO) { jsonGuard { block() } }
    }

    /** The library's interface version; [start] refuses a mismatch. */
    fun apiVersion(): Int = Native.apiVersion()

    /** The engine's version and commit, for About (T07): "0.1.0 (abc1234)". */
    fun version(): String = Native.version() ?: "unknown"

    /** A font for a script ("Latn", "Beng", "Deva", ...). Waits for the start, so it lands after the cache folder. */
    suspend fun registerFont(script: String, path: String) = io {
        Native.registerFont(script, path)
    }

    /**
     * A font of a named [family] for one [script], for the reader's font
     * menu ([LayoutOptions.font]). Scripts the family lacks use the
     * [registerFont] fonts. Register before the first layout.
     */
    suspend fun registerFontFamily(family: String, script: String, path: String) = io {
        Native.registerFontFamily(family, script, path)
    }

    /** One of the 14 standard PDF fonts ("Helvetica", "Times-Roman", ...). */
    suspend fun registerStandardFont(name: String, path: String) = io {
        Native.registerStandardFont(name, path)
    }

    /**
     * The app's reading colours (ARGB) for theme [code], 16 to 63: page,
     * text and links. Render calls then take that code. Built in: 0 paper,
     * 1 sepia, 2 dusk, 3 night, 4 original.
     */
    suspend fun setThemeColors(code: Int, background: Int, text: Int, link: Int) = io {
        if (Native.setThemeColors(code, background, text, link) != 0) throw failure("setThemeColors")
    }

    // --- opening books -------------------------------------------------

    /**
     * Opens a book file. [password] is for PDFs with a user password: a
     * book that needs one fails with [EngineError.PasswordNeeded], a wrong
     * one with [EngineError.WrongPassword].
     */
    suspend fun open(path: String, password: String? = null): Book {
        gate.await()
        return acquireSafely(Dispatchers.IO, {
            val handle = Native.openPath(path, password)
            if (handle == 0L) throw failure("openPath")
            Book(handle, bookDispatcher())
        }, { it.close() })
    }

    /**
     * Opens a book from a file descriptor (a content URI); [name] is the
     * display name. The engine duplicates the descriptor, so the caller
     * may close its own.
     */
    suspend fun open(fd: ParcelFileDescriptor, name: String?, password: String? = null): Book {
        gate.await()
        return acquireSafely(Dispatchers.IO, {
            val handle = Native.openFd(fd.fd, name, password)
            if (handle == 0L) throw failure("openFd")
            Book(handle, bookDispatcher())
        }, { it.close() })
    }

    /**
     * Opens the book at [path], runs [block] with it and closes it, also
     * when [block] fails or the caller is cancelled. Use this unless the
     * book stays open for a screen.
     */
    suspend fun <R> withBook(path: String, password: String? = null, block: suspend (Book) -> R): R =
        using({ open(path, password) }, { it.close() }, block)

    /** [withBook] for a descriptor. */
    suspend fun <R> withBook(fd: ParcelFileDescriptor, name: String?, password: String? = null, block: suspend (Book) -> R): R =
        using({ open(fd, name, password) }, { it.close() }, block)

    // --- files looked at, not opened ------------------------------------

    /** What a file is without opening the book (library scan, X01, X02, X03, X10). */
    suspend fun peek(path: String): PeekInfo = io {
        EngineJson.peek(Native.peek(path) ?: throw failure("peek"))
    }

    /** [peek] for a descriptor; [name] (the display name) helps recognise KFX, Topaz, CBR and CB7. */
    suspend fun peek(fd: ParcelFileDescriptor, name: String?): PeekInfo = io {
        EngineJson.peek(Native.peekFd(fd.fd, name) ?: throw failure("peekFd"))
    }

    /**
     * Draws the cover of a book that may not open (DRM, password) fitted
     * into [bitmap]; null when there is none to draw.
     */
    suspend fun renderPeekCover(path: String, bitmap: Bitmap): DrawnSize? {
        checkBitmap(bitmap)
        return io {
            val packed = Native.renderPeekCover(path, bitmap)
            if (packed < 0L) throw failure("renderPeekCover")
            DrawnSize.unpack(packed)
        }
    }

    /** [renderPeekCover] for a descriptor (a book from the system file picker); [name] helps tell its format. */
    suspend fun renderPeekCover(fd: ParcelFileDescriptor, name: String?, bitmap: Bitmap): DrawnSize? {
        checkBitmap(bitmap)
        return io {
            val packed = Native.renderPeekCoverFd(fd.fd, name, bitmap)
            if (packed < 0L) throw failure("renderPeekCoverFd")
            DrawnSize.unpack(packed)
        }
    }

    /**
     * 16 hex digits naming the file's content (its size, first and last
     * 64 KB): relink (X04), duplicates (X06), changes (X11). Regular files
     * only: a pipe fails with [EngineError.Io] (copy such a book first).
     */
    suspend fun fingerprint(path: String): String = io {
        Native.fingerprint(path) ?: throw failure("fingerprint")
    }

    /** [fingerprint] of a descriptor; its read position is left alone. Not for pipes. */
    suspend fun fingerprint(fd: ParcelFileDescriptor): String = io {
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

/**
 * The engine draws only into mutable ARGB_8888 bitmaps with a tight
 * stride; anything else would come back as a vague kind 11 error.
 */
internal fun checkBitmap(bitmap: Bitmap) {
    require(!bitmap.isRecycled) { "the bitmap is recycled" }
    require(bitmap.config == Bitmap.Config.ARGB_8888) { "the engine draws only into ARGB_8888 bitmaps" }
    require(bitmap.isMutable) { "the engine draws only into mutable bitmaps" }
}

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
