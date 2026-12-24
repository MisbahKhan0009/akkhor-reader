package dev.akkhor.reader.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.passwords.PasswordStore
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.design.ReadingTheme
import dev.akkhor.reader.design.ReadingThemes
import dev.akkhor.reader.engine.Book
import dev.akkhor.reader.engine.BookFormat
import dev.akkhor.reader.engine.Engine
import dev.akkhor.reader.engine.EngineError
import dev.akkhor.reader.engine.EngineUnavailable
import dev.akkhor.reader.engine.LayoutOptions
import dev.akkhor.reader.reader.logic.BookFont
import dev.akkhor.reader.reader.logic.Chapter
import dev.akkhor.reader.reader.logic.Chapters
import dev.akkhor.reader.reader.logic.LayoutCount
import dev.akkhor.reader.reader.logic.Move
import dev.akkhor.reader.reader.logic.PageNumbers
import dev.akkhor.reader.reader.logic.PageWindow
import dev.akkhor.reader.reader.logic.ReaderAppearance
import dev.akkhor.reader.reader.logic.ScreenPager
import dev.akkhor.reader.reader.logic.ScreenRef
import dev.akkhor.reader.reader.logic.StartPlace
import dev.akkhor.reader.reader.logic.Target
import dev.akkhor.reader.reader.logic.Turn
import dev.akkhor.reader.reader.logic.layoutKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.roundToInt

/** Why a book did not open (X02). */
enum class OpenProblem { DAMAGED, GONE, NO_ACCESS, PROTECTED, UNSUPPORTED, ENGINE }

/** How far the opening is. */
internal sealed interface Stage {
    data object Opening : Stage

    /** X10. [tries] counts the wrong passwords, so each one shakes the panel. */
    data class Password(val tries: Int, val checking: Boolean = false) : Stage

    data class Failed(val problem: OpenProblem) : Stage

    data object Ready : Stage
}

/**
 * The space the book is laid out in, in pixels: the immersive page (R01).
 * It changes with the window, never with the controls.
 */
internal data class ReaderFrame(
    val width: Int,
    val height: Int,
    val density: Float,
    /** Status and navigation bar insets. */
    val insetTop: Int,
    val insetBottom: Int,
) {
    fun px(dp: Float): Int = (dp * density).roundToInt()

    /** The text bitmap: [EDGE] in from the sides and a little above and below the lines, so no letter is cut. */
    val textLeft: Int get() = px(EDGE)
    val textTop: Int get() = insetTop + px(32f - PAD)
    val textWidth: Int get() = width - 2 * textLeft
    val textHeight: Int get() = height - insetBottom - px(36f - PAD) - textTop

    /** The box a PDF or comic page fits into (R06, immersive: 8 dp at the sides). */
    val pageWidth: Int get() = width - 2 * px(8f)
    val pageHeight: Int get() = height - insetTop - insetBottom - px(16f)

    val usable: Boolean get() = textWidth > px(80f) && textHeight > px(80f)

    companion object {
        const val EDGE = 10f
        const val PAD = 8f
    }
}

/** What the page canvas draws: the window and which kind of screens it holds. */
internal class Shot(
    val window: PageWindow<Bitmap>,
    val pages: Boolean,
    val frame: ReaderFrame,
    /** The theme the current screen was drawn in: the ground around it changes only with it. */
    val theme: ReadingTheme,
    /** Pages drawn as printed, on white paper of their own. */
    val original: Boolean,
)

/** A place to go back to after a jump: "Back to page 9". */
internal data class BackPoint(val locator: String, val ref: ScreenRef, val progress: Double, val id: Long)

/** Work that must finish after the reader is gone: closing the engine's book, the last save. */
private val afterwards = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/**
 * One open book, from the tap in the Library to Back. It lives in the
 * activity's ViewModel, so a rotation keeps it, and is used from the main
 * thread only; the engine works on its own threads. [close] always
 * closes the engine's book, whatever state it is in.
 */
internal class ReaderSession(context: Context, val bookId: Long, dark: Boolean) {
    private val app = context.applicationContext
    private val db = AkkhorDatabase.get(app)
    private val settings = Settings(app)
    private val vault = PasswordVault(PasswordStore(app))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var began = SystemClock.elapsedRealtime()
    private var darkPhone by mutableStateOf(dark)

    var stage by mutableStateOf<Stage>(Stage.Opening)
        private set
    var row by mutableStateOf<BookEntity?>(null)
        private set
    var look by mutableStateOf(ReaderAppearance())
        private set
    var shot by mutableStateOf<Shot?>(null)
        private set
    var chapters by mutableStateOf(Chapters(emptyList()))
        private set

    /** Pages of the whole book; null until the count is done (percentages meanwhile). */
    var count by mutableStateOf<LayoutCount?>(null)
        private set

    /** About how many characters the book has, for "6 min left"; null until measured. */
    var characters by mutableStateOf<Int?>(null)
        private set

    /** The end card is up (R11). */
    var ended by mutableStateOf(false)
        private set
    /** The next unfinished book of the folder, for the end card. */
    var nextBook by mutableStateOf<BookEntity?>(null)
        private set
    var backPoint by mutableStateOf<BackPoint?>(null)
        private set
    var format by mutableStateOf<BookFormat?>(null)
        private set

    /** A PDF whose text can be reflowed; false for a scan. */
    var canReflow by mutableStateOf(false)
        private set

    /** The first time this book is read: the controls show for a moment (R10). */
    var firstOpen = false
        private set

    /** The greeting is over, or the reader took the controls in hand; until then a rotation begins it again. */
    fun greeted() {
        firstOpen = false
    }

    /** Told of each turn and jump before the new page shows, so the slide starts on the same frame. */
    var onMove: (Move) -> Unit = {}

    private var book: Book? = null
    private var password: String? = null
    private var frame: ReaderFrame? = null
    private var pager: ScreenPager<Bitmap>? = null
    private var pool: List<Bitmap> = emptyList()

    /** Bitmaps of an earlier size or view, freed once the new page shows. */
    private var old: List<Bitmap> = emptyList()
    private var flow: FlowSource? = null
    private var pages: PageSource? = null
    private var start = StartPlace(null)
    private var units = 0
    private var pageCount = 0
    private var saveJob: Job? = null
    private var countJob: Job? = null
    private var lookJob: Job? = null
    private var unsaved = false
    var closed = false
        private set

    /** Whether pages are shown (PDF, comic), not reflowed text. */
    val pageView: Boolean get() = format == BookFormat.CBZ || (format == BookFormat.PDF && !look.reflow)

    val theme: ReadingTheme get() = themeOf(look, pageView)

    /** How far the reader is, 0 to 1. The last page is the whole book, not where that page starts. */
    val progress: Double get() = shot?.window?.let { if (it.atEnd) 1.0 else it.current?.progress } ?: 0.0

    /** The engine draws the page as printed. */
    val original: Boolean get() = pageView && look.pageTheme == null

    init {
        scope.launch { start() }
    }

    private fun themeOf(look: ReaderAppearance, pageView: Boolean): ReadingTheme {
        val id = if (pageView) look.pageTheme else look.theme
        return ReadingThemes.all.firstOrNull { it.id == id } ?: if (darkPhone) ReadingThemes.Dusk else ReadingThemes.Paper
    }

    // --- opening ---------------------------------------------------------

    private suspend fun start() {
        val found = db.books().get(bookId)
        if (found == null) {
            stage = Stage.Failed(OpenProblem.GONE)
            return
        }
        row = found
        firstOpen = found.openedAt == null
        look = ReaderAppearance.fromJson(found.appearance)
            ?: ReaderAppearance.fromJson(settings.flow.first().readerAppearance)?.forNextBook()
            ?: ReaderAppearance()
        ReaderFonts.register()
        val kept = found.fingerprint?.let { vault.find(it) }
        tryOpen(kept, tries = 0)
    }

    /** The password typed in X10. */
    fun enterPassword(text: String, remember: Boolean) {
        val at = stage as? Stage.Password ?: return
        if (at.checking || text.isEmpty()) return
        stage = at.copy(checking = true)
        began = SystemClock.elapsedRealtime()
        scope.launch {
            tryOpen(text, at.tries)
            if (stage == Stage.Ready && remember) row?.fingerprint?.let { vault.keep(it, text) }
        }
    }

    private suspend fun tryOpen(with: String?, tries: Int) {
        val r = row ?: return
        try {
            val opened = openFile(r, with)
            if (closed) {
                afterwards.launch { opened.close() }
                return
            }
            book = opened
            password = with
            ready(opened, r)
        } catch (e: CancellationException) {
            throw e
        } catch (_: EngineError.PasswordNeeded) {
            stage = Stage.Password(tries)
        } catch (_: EngineError.WrongPassword) {
            // A remembered password that no longer opens the file is asked for, not shown as a mistake.
            stage = Stage.Password(if ((stage as? Stage.Password)?.checking == true) tries + 1 else tries)
        } catch (e: Exception) {
            Log.w(TAG, "open failed: ${e.javaClass.simpleName}")
            stage = Stage.Failed(problemOf(e))
        }
    }

    private suspend fun ready(book: Book, r: BookEntity) {
        val kind = book.format()
        format = kind
        if (kind == BookFormat.PDF && look.reflow) {
            canReflow = attempt { book.info() }?.reflowable == true
            if (!canReflow) look = look.copy(reflow = false)
        }
        if (kind.isPageBook) pageCount = book.count()
        if (!pageView) units = book.chapterCount()
        // Before anything that can wait: a new window size may come at any moment.
        start = StartPlace(r.locator)
        stage = Stage.Ready
        build()
        db.books().markOpened(bookId, System.currentTimeMillis())
    }

    private suspend fun openFile(r: BookEntity, password: String?): Book {
        if (!r.path.startsWith("content:")) return Engine.open(r.path, password)
        var fd: ParcelFileDescriptor? = null
        try {
            withContext(Dispatchers.IO) { fd = app.contentResolver.openFileDescriptor(Uri.parse(r.path), "r") }
            // Not inside withContext: a cancel there would drop an open book.
            // The engine keeps its own copy of the descriptor.
            return Engine.open(fd ?: throw FileNotFoundException(r.name), r.name, password)
        } finally {
            fd?.close()
        }
    }

    private fun problemOf(e: Exception): OpenProblem = when (e) {
        is EngineError.NotFound, is FileNotFoundException -> OpenProblem.GONE
        is EngineError.Io, is SecurityException, is IOException ->
            if (row?.path?.startsWith("content:") == false && !File(row?.path.orEmpty()).exists()) OpenProblem.GONE else OpenProblem.NO_ACCESS
        is EngineError.Protected -> OpenProblem.PROTECTED
        is EngineError.Unsupported, is EngineError.UnknownFormat -> OpenProblem.UNSUPPORTED
        is EngineUnavailable -> OpenProblem.ENGINE
        else -> OpenProblem.DAMAGED
    }

    // --- the page ----------------------------------------------------------

    /** The window's size, from the screen; a new one (a rotation) lays the book out again at the same place. */
    fun setFrame(to: ReaderFrame) {
        if (to == frame || !to.usable) return
        frame = to
        if (stage == Stage.Ready) build()
    }

    /** Makes the pager for the present frame and view, where the reader is. */
    private fun build() {
        val b = book ?: return
        val f = frame ?: return
        if (stage != Stage.Ready) return
        val at = start.target(pager?.anchor)
        pager?.stop()
        val view = pageView
        val source = if (view) {
            flow = null
            PageSource(b, pageCount, f.pageWidth, f.pageHeight, themeCode()).also { pages = it }
        } else {
            pages = null
            FlowSource(b, units, f.textWidth, f.textHeight, options(f), themeCode()).also { flow = it }
        }
        val w = if (view) f.pageWidth else f.textWidth
        val h = if (view) f.pageHeight else f.textHeight
        old = old + pool
        pool = List(3) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
        val mine = pool
        countJob?.cancel()
        countJob = null
        count = null
        val made = ScreenPager(source, mine, scope) { window, move -> changed(window, move, view, f) }
        pager = made
        made.goTo(at)
    }

    private fun changed(window: PageWindow<Bitmap>, move: Move, view: Boolean, f: ReaderFrame) {
        if (closed) return
        if (window.current == null) return
        if (shot == null) Log.i(TIMING, "first page ${SystemClock.elapsedRealtime() - began} ms ${format?.id}")
        if (move == Move.END) {
            // The turn was asked for before anyone knew this is the last page.
            finish()
            return
        }
        onMove(move)
        val before = shot
        shot = if (before != null && before.window.current === window.current) {
            Shot(window, view, f, before.theme, before.original)
        } else {
            Shot(window, view, f, theme, original)
        }
        // A quick small draw shows before the jump is over: the place is not reached yet.
        if (window.current.sharp && pager?.isLost == false) start.shown()
        if (move != Move.NONE) {
            ended = false
            saveSoon()
        }
        if (old.isNotEmpty() && pool.any { it === window.current.bitmap }) {
            val gone = old
            old = emptyList()
            val b = book
            scope.launch { free(gone) { attempt { b?.format() } } }
        }
        // The neighbours are drawn: now the slower work may use the phone.
        if (countJob == null && (window.next != null || window.atEnd)) startCount()
    }

    /**
     * Gives the memory of [gone] back at once, not when the collector
     * gets to it: a page is some megabytes. Not before the last frame that
     * showed them is over, and not before [lastCall], which waits in line
     * behind any draw into them.
     */
    private suspend fun free(gone: List<Bitmap>, lastCall: suspend () -> Unit) {
        delay(300)
        lastCall()
        gone.forEach { it.recycle() }
    }

    private fun options(f: ReaderFrame): LayoutOptions {
        val side = (look.margins.dp - ReaderFrame.EDGE) * f.density
        val pad = ReaderFrame.PAD * f.density
        return LayoutOptions(
            textSize = look.size * f.density,
            lineHeight = look.spacing.lines,
            marginLeft = side,
            marginRight = side,
            marginTop = pad,
            marginBottom = pad,
            justify = look.justify,
            font = if (look.font == BookFont.SANS) ReaderFonts.SANS else null,
        )
    }

    private fun themeCode(): Int = if (original) ORIGINAL else ReaderFonts.THEMES + theme.engineCode

    // --- turning and jumping -------------------------------------------------

    /** One page forward or back. Past the last page the end card comes up and the book is finished (R11). */
    fun turn(by: Int, owe: Boolean = true): Turn {
        if (ended) {
            if (by < 0) ended = false
            return Turn.AT_END
        }
        val turned = pager?.turn(by, owe) ?: return Turn.WAITING
        if (turned == Turn.AT_END) finish()
        return turned
    }

    /** Jumps to a page number (from 1). */
    fun goToPage(page: Int) {
        val ref = if (pageView) ScreenRef((page - 1).coerceIn(0, (pageCount - 1).coerceAtLeast(0)), 0) else count?.numbers?.refOf(page) ?: return
        jump(Target.Screen(ref))
    }

    fun goToChapter(chapter: Chapter) = jump(Target.Place(chapter.locator))

    /** Jumps to a share of the book, 0 to 1: the side bar and "percent". */
    fun goToProgress(progress: Double) {
        val p = progress.coerceIn(0.0, 1.0)
        if (pageView) {
            jump(Target.Screen(ScreenRef((p * pageCount).toInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0)), 0)))
            return
        }
        val b = book ?: return
        scope.launch {
            val place = attempt { b.locatorAtProgress(p) } ?: return@launch
            jump(Target.Place(place))
        }
    }

    /** From the end card to the first page. */
    fun startAgain() {
        ended = false
        jump(Target.Screen(ScreenRef(0, 0)), back = false)
    }

    fun goBack() {
        val to = backPoint ?: return
        backPoint = null
        jump(Target.Place(to.locator), back = false)
    }

    fun dropBackPoint(id: Long) {
        if (backPoint?.id == id) backPoint = null
    }

    private fun jump(to: Target, back: Boolean = true) {
        val from = shot?.window?.current
        val anchor = pager?.anchor
        if (back && from != null && anchor != null) {
            backPoint = BackPoint(anchor, from.ref, progress, SystemClock.elapsedRealtimeNanos())
        }
        ended = false
        pager?.goTo(to)
    }

    private fun finish() {
        if (ended) return
        ended = true
        setFinished(true)
        findNext()
        saveJob?.cancel()
        unsaved = false
        val anchor = pager?.takeIf { !it.isLost }?.anchor ?: return
        val total = count?.numbers?.total
        afterwards.launch { db.books().savePosition(bookId, anchor, 1.0, total, total) }
    }

    private fun findNext() {
        val here = row ?: return
        scope.launch {
            val all = db.books().observeLibrary().first()
            nextBook = withContext(Dispatchers.Default) {
                val name = here.name.lowercase()
                val open = all
                    .filter { it.folder == here.folder && it.supported && !it.isProtected && it.id != here.id && it.status != BookStatus.FINISHED }
                    .sortedBy { it.name.lowercase() }
                open.firstOrNull { it.name.lowercase() > name } ?: open.firstOrNull()
            }
        }
    }

    /** The switch on the end card. */
    fun setFinished(finished: Boolean) {
        val now = if (finished) System.currentTimeMillis() else null
        val status = if (finished) BookStatus.FINISHED else BookStatus.READING
        row = row?.copy(status = status, finishedAt = now)
        afterwards.launch { db.books().setStatus(listOf(bookId), status, now) }
    }

    // --- the look --------------------------------------------------------------

    /** A change in Appearance (S05): saved for this book and as the start for the next one, shown at once. */
    fun changeLook(to: ReaderAppearance) {
        val from = look
        if (to == from) return
        val viewBefore = pageView
        look = to
        lookJob?.cancel()
        lookJob = scope.launch {
            delay(400)
            saveLook()
        }
        if (pageView != viewBefore) {
            switchView()
            return
        }
        val f = frame ?: return
        val moved = flow?.look(options(f), themeCode()) ?: false
        pages?.look(themeCode())
        if (moved) {
            countJob?.cancel()
            countJob = null
            count = null
        }
        if (moved || themeOf(from, viewBefore) != theme || (from.pageTheme == null) != (to.pageTheme == null)) pager?.reload()
    }

    /** The phone went light or dark: a book without a theme of its own follows. */
    fun setDark(dark: Boolean) {
        if (dark == darkPhone) return
        darkPhone = dark
        val f = frame ?: return
        flow?.look(options(f), themeCode())
        pages?.look(themeCode())
        pager?.reload()
    }

    private fun saveLook() {
        val json = look.toJson()
        val next = look.forNextBook().toJson()
        lookJob = null
        afterwards.launch {
            db.books().setAppearance(bookId, json)
            settings.setReaderAppearance(next)
        }
    }

    /** PDF pages to reflowed text and back, at the same place (R06, R07). */
    private fun switchView() {
        val b = book ?: return
        countJob?.cancel()
        countJob = null
        pager?.stop()
        scope.launch {
            if (!pageView && units == 0) units = attempt { b.chapterCount() } ?: 0
            if (!pageView && units == 0) {
                look = look.copy(reflow = false)
                canReflow = false
            }
            build()
        }
    }

    // --- contents and page numbers ------------------------------------------------

    /**
     * Reads the contents and counts every unit's screens, on a second
     * book of the same file so a turn never waits for it. A count kept
     * from last time is used when the layout is the same.
     */
    private fun startCount() {
        val f = frame ?: return
        val r = row ?: return
        val view = pageView
        val with = options(f)
        val key = layoutKey(f.textWidth, f.textHeight, with.toJson(), Engine.version())
        val all = units
        countJob = scope.launch {
            if (view) {
                // Asked for after the first page: for a PDF it can take some hundred milliseconds.
                if (format == BookFormat.PDF && !canReflow) canReflow = attempt { book?.info() }?.reflowable == true
                if (chapters.all.isEmpty()) chapters = Chapters(readContents(book ?: return@launch))
                count = LayoutCount(
                    PageNumbers(IntArray(pageCount) { 1 }),
                    chapters.all.map { ScreenRef(pageOf(it.locator) ?: 0, 0) },
                )
                savePage()
                return@launch
            }
            // A size being dragged ends in one count, not twenty.
            delay(500)
            val second = try {
                openFile(r, password)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            try {
                if (chapters.all.isEmpty()) chapters = Chapters(readContents(second))
                if (characters == null) characters = measure(second)
                val entries = chapters.all
                val stored = row?.takeIf { it.layoutKey == key }?.screenCounts
                val done = LayoutCount.decode(stored, all, entries.size) ?: countAll(second, all, f, with, entries)
                count = done
                savePage()
                if (stored == null) {
                    val text = done.encode()
                    row = row?.copy(layoutKey = key, screenCounts = text)
                    db.books().setScreenCounts(bookId, key, text)
                }
            } finally {
                withContext(NonCancellable) { second.close() }
            }
        }
    }

    /** Progress runs with the text, so three hundredths of the book say how long it is. */
    private suspend fun measure(from: Book): Int? {
        var found = 0
        for (at in listOf(0.2, 0.5, 0.8)) {
            val text = attempt { from.textOfRange(from.locatorAtProgress(at), from.locatorAtProgress(at + 0.01)) } ?: return null
            found += text.length
        }
        return found * 100 / 3
    }

    private suspend fun readContents(from: Book): List<Chapter> =
        attempt { from.outline() }.orEmpty().map { Chapter(it.title.trim(), it.level, it.locator, it.progress) }

    private suspend fun countAll(b: Book, all: Int, f: ReaderFrame, with: LayoutOptions, entries: List<Chapter>): LayoutCount {
        val units = entries.map { e -> attempt { b.chapterOfLocator(flowPlace(b, e.locator)) } ?: 0 }
        val refs = Array(entries.size) { ScreenRef(units[it], 0) }
        val screens = IntArray(all)
        for (u in 0 until all) {
            screens[u] = attempt { b.layoutChapter(u, f.textWidth, f.textHeight, with) } ?: 1
            units.forEachIndexed { i, unit ->
                if (unit == u) refs[i] = ScreenRef(u, attempt { b.screenOfLocator(flowPlace(b, entries[i].locator)) } ?: 0)
            }
        }
        return LayoutCount(PageNumbers(screens), refs.asList())
    }

    private suspend fun flowPlace(b: Book, locator: String): String = if (isPagePlace(locator)) b.convertLocator(locator) else locator

    /** An engine call whose failure only means "not known". */
    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // --- tiles of a zoomed page ----------------------------------------------------

    /** Draws one tile of [page] at [zoom] times its fitted size; false when it could not. */
    suspend fun drawTile(page: Int, zoom: Float, x: Int, y: Int, into: Bitmap): Boolean {
        val b = book ?: return false
        val source = pages ?: return false
        return attempt {
            b.renderPageTile(page, source.scaleOf(page) * zoom, x, y, into, source.themeCode)
            true
        } ?: false
    }

    // --- saving and closing ------------------------------------------------------------

    private fun saveSoon() {
        unsaved = true
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1000)
            save()
        }
    }

    /** Writes the place now: when the app stops, and before closing. */
    fun save() {
        if (lookJob?.isActive == true) {
            lookJob?.cancel()
            saveLook()
        }
        if (!unsaved) return
        // An unreadable screen is not a place: the last good one stays saved.
        val place = pager?.takeIf { !it.isLost }?.anchor ?: return
        if (shot == null) return
        val progress = progress
        val page = pageShown()
        unsaved = false
        afterwards.launch { db.books().savePosition(bookId, place, progress, page?.first, page?.second) }
    }

    /** The page on screen and of how many, as the bars say it; null until the pages are counted. */
    private fun pageShown(): Pair<Int, Int>? {
        val n = count?.numbers ?: return null
        val at = shot?.window?.current ?: return null
        return n.pageOf(at.ref) to n.total
    }

    /** The count is there: the saved place gets its page, for the hero card. */
    private fun savePage() {
        val (page, total) = pageShown() ?: return
        if (pager?.isLost != false) return
        afterwards.launch { db.books().setPage(bookId, page, total) }
    }

    /** Takes the book out of the library; the file stays (X02). */
    fun removeFromLibrary() {
        afterwards.launch { db.books().setRemoved(listOf(bookId), true) }
    }

    fun trim() {
        val b = book ?: return
        scope.launch { attempt { b.trimMemory() } }
    }

    fun close() {
        if (closed) return
        save()
        closed = true
        pager?.stop()
        scope.cancel()
        val b = book
        book = null
        // After the calls already running or queued on it.
        val gone = pool + old
        if (b != null) afterwards.launch { free(gone) { b.close() } }
    }

    private companion object {
        const val TAG = "AkkhorReader"

        /** The tag the smoke test prints. */
        const val TIMING = "AkkhorTiming"
        const val ORIGINAL = 4
    }
}
