package dev.akkhor.reader.engine

import android.graphics.Bitmap
import dev.akkhor.Native
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * One open book. Every call runs on the book's own dispatcher, so calls
 * queue in order (the engine runs calls on one book one at a time anyway)
 * and never block the main thread. Failures throw [EngineError]. Bitmaps
 * are the caller's: the wrapper never allocates them.
 *
 * Reading units: [chapterCount] counts the units of reflowed text (a
 * chapter, or part of a long one). [layoutChapter] lays out one unit;
 * screen calls work on the laid-out unit. Locators (strings) are what the
 * app stores; packed [TextPosition]s belong to one view.
 */
class Book internal constructor(
    /** The engine handle; never reused after [close]. */
    val handle: Long,
    private val dispatcher: CoroutineDispatcher,
) {
    @Volatile
    var isClosed: Boolean = false
        private set

    /**
     * Runs [block] on the book's dispatcher. The block makes its engine
     * calls and checks them without suspending, so the error kind read by
     * [failure] belongs to that call's thread. A JSON answer of an
     * unexpected shape becomes [EngineError.Internal].
     */
    private suspend inline fun <T> call(crossinline block: () -> T): T = withContext(dispatcher) { jsonGuard { block() } }

    // --- the book ------------------------------------------------------

    suspend fun format(): BookFormat = call {
        val code = Native.format(handle)
        if (code < 0) throw failure("format")
        BookFormat.ofCode(code) ?: throw EngineError.Other(EngineError.NONE, "unknown format code $code")
    }

    /** PDF and comic pages; the book's own chapters for reflowed books (1 for TXT). */
    suspend fun count(): Int = call { nonNegative(Native.count(handle), "count") }

    suspend fun info(): BookInfo = call {
        EngineJson.info(Native.info(handle) ?: throw failure("info"))
    }

    /** Draws the cover fitted into [bitmap] (top left); null when there is none (draw a placeholder). */
    suspend fun renderCover(bitmap: Bitmap): DrawnSize? = call {
        checkBitmap(bitmap)
        val packed = Native.renderCover(handle, bitmap)
        if (packed < 0L) throw failure("renderCover")
        DrawnSize.unpack(packed)
    }

    /** The table of contents, for every format, in book order. Call once per open and keep it. */
    suspend fun outline(): List<OutlineEntry> = call {
        EngineJson.outline(Native.outline(handle) ?: throw failure("outline"))
    }

    /** Frees caches; call from onTrimMemory. */
    suspend fun trimMemory() = call {
        if (Native.trimMemory(handle) < 0) throw failure("trimMemory")
    }

    // --- page view: PDF and comics -------------------------------------

    suspend fun pageSize(page: Int): PageSize = call {
        val w = Native.pageWidth(handle, page)
        if (w < 0f) throw failure("pageWidth")
        val h = Native.pageHeight(handle, page)
        if (h < 0f) throw failure("pageHeight")
        PageSize(w, h)
    }

    /**
     * Draws the tile of [page] at [scale] (pixels per point, or per comic
     * pixel) whose top left is ([x], [y]); the tile is the bitmap's size.
     */
    suspend fun renderPageTile(page: Int, scale: Float, x: Int, y: Int, bitmap: Bitmap, theme: Int) = call {
        checkBitmap(bitmap)
        if (Native.renderPageTile(handle, page, scale, x, y, bitmap, theme) != 0) throw failure("renderPageTile")
    }

    /**
     * Several tiles of one page; how many were drawn before
     * [cancelRendering] stopped it. Cancelling the coroutine calls
     * [cancelRendering] at once; a call still queued does not run.
     */
    suspend fun renderPageTiles(
        page: Int,
        scale: Float,
        bitmaps: Array<Bitmap>,
        xs: IntArray,
        ys: IntArray,
        theme: Int,
    ): Int {
        require(bitmaps.size == xs.size && xs.size == ys.size) { "one x and one y per bitmap" }
        bitmaps.forEach(::checkBitmap)
        return stopOnCancel({ cancelRendering() }) {
            call { nonNegative(Native.renderPageTiles(handle, page, scale, bitmaps, xs, ys, theme), "renderPageTiles") }
        }
    }

    /**
     * Stops a batch of tiles before its next tile. Not queued: it has to
     * reach the engine while a render runs.
     */
    fun cancelRendering() = Native.cancelRendering(handle)

    suspend fun pdfPageText(page: Int): String = call { Native.pdfPageText(handle, page) ?: throw failure("pdfPageText") }

    /** The text position under a page point (PDF points); null if the page has no text there. */
    suspend fun pdfHitTest(page: Int, x: Float, y: Float): TextPosition? = call {
        Native.pdfHitTest(handle, page, x, y).takeIf { it >= 0L }?.let(::TextPosition)
    }

    suspend fun pdfWordAt(pos: TextPosition): TextRange = call {
        EnginePacking.range(nullable(Native.pdfWordAt(handle, pos.packed))) ?: throw failure("pdfWordAt")
    }

    suspend fun pdfSelectionRects(start: TextPosition, end: TextPosition): List<TextRect> = call {
        EnginePacking.rects(nullable(Native.pdfSelectionRects(handle, start.packed, end.packed)) ?: throw failure("pdfSelectionRects"))
    }

    suspend fun pdfTextBetween(start: TextPosition, end: TextPosition): String = call {
        Native.pdfTextBetween(handle, start.packed, end.packed) ?: throw failure("pdfTextBetween")
    }

    suspend fun pdfSearch(page: Int, query: String): List<TextRange> = call {
        EnginePacking.ranges(nullable(Native.pdfSearch(handle, page, query)) ?: throw failure("pdfSearch"))
    }

    // --- PDF pages as a new PDF (S07, S08, S14) ---------------------------

    /**
     * Saves [pages] (0-based, in this order) as a new PDF at [path] in one
     * call; the bytes written. Encrypted PDFs fail with [EngineError.Protected].
     */
    suspend fun pdfWritePages(pages: IntArray, path: String): Long = call {
        val n = Native.pdfWritePages(handle, pages, path)
        if (n < 0L) throw failure("pdfWritePages")
        n
    }

    /**
     * The exact size in bytes of the PDF these pages make (S08). It walks
     * every object of the pages, about as long as writing them: call it
     * on a second [Book] of the same file, debounced while the range is
     * being chosen, so the reader's book never waits.
     */
    suspend fun pdfEstimateSize(pages: IntArray): Long = call {
        val n = Native.pdfEstimateSize(handle, pages)
        if (n < 0L) throw failure("pdfEstimateSize")
        n
    }

    /** Starts writing [pages] as a new PDF at [path] with progress (S14). */
    suspend fun pdfWriteStart(pages: IntArray, path: String): PdfExport = acquireSafely(dispatcher, {
        val id = Native.pdfWriteStart(handle, pages, path)
        if (id == 0L) throw failure("pdfWriteStart")
        PdfExport(id, this)
    }, { it.cancel() })

    /**
     * Writes [pages] to [path] start to end, reporting progress 0 to 1.
     * Cancelling the coroutine stops the export and deletes the partial file.
     */
    suspend fun pdfWrite(pages: IntArray, path: String, onProgress: (Float) -> Unit = {}) {
        val export = pdfWriteStart(pages, path)
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val p = export.next()
                onProgress(p)
                if (p >= 1f) return
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) { export.cancel() }
            throw e
        }
    }

    internal suspend fun pdfWriteNext(id: Long): Float = call {
        val p = Native.pdfWriteNext(id)
        if (p < 0f) throw failure("pdfWriteNext")
        p
    }

    // --- reflowed text (EPUB, TXT, MOBI, FB2, PDF reflow) ------------------

    /** Reading units: chapters, parts of long chapters, a PDF's reflow chapters. */
    suspend fun chapterCount(): Int = call { nonNegative(Native.chapterCount(handle), "chapterCount") }

    /** Lays out unit [chapter] for a [width] x [height] pixel screen; the number of screens. */
    suspend fun layoutChapter(chapter: Int, width: Int, height: Int, options: LayoutOptions = LayoutOptions.Default): Int {
        val json = options.toJson()
        return call { nonNegative(Native.layoutChapter(handle, chapter, width, height, json), "layoutChapter") }
    }

    /**
     * Screens unit [chapter] takes with these options, without changing the
     * laid-out unit: page numbers for the whole book. Use a second [Book]
     * on the same file so the reader's book never waits for the count.
     */
    suspend fun chapterScreenCount(chapter: Int, width: Int, height: Int, options: LayoutOptions = LayoutOptions.Default): Int {
        val json = options.toJson()
        return call { nonNegative(Native.chapterScreenCount(handle, chapter, width, height, json), "chapterScreenCount") }
    }

    /** Draws [screen] of the laid-out unit; the bitmap must be the laid-out size. */
    suspend fun renderFlowPage(screen: Int, bitmap: Bitmap, theme: Int) = call {
        checkBitmap(bitmap)
        if (Native.renderFlowPage(handle, screen, bitmap, theme) != 0) throw failure("renderFlowPage")
    }

    /** The pictures on [screen] of the laid-out unit (R07, R08). */
    suspend fun picturesOnScreen(screen: Int): List<Picture> = call {
        EngineJson.pictures(Native.picturesOnScreen(handle, screen) ?: throw failure("picturesOnScreen"))
    }

    /** Draws the whole picture [id] of [screen] fitted into [bitmap]; the size drawn. */
    suspend fun renderPicture(screen: Int, id: Int, bitmap: Bitmap): DrawnSize = call {
        checkBitmap(bitmap)
        val packed = Native.renderPicture(handle, screen, id, bitmap)
        if (packed < 0L) throw failure("renderPicture")
        DrawnSize.unpack(packed) ?: DrawnSize(0, 0)
    }

    /** The paragraphs on [screen] in reading order: one TalkBack node each (X12). */
    suspend fun paragraphsOnScreen(screen: Int): List<Paragraph> = call {
        EngineJson.paragraphs(Native.paragraphsOnScreen(handle, screen) ?: throw failure("paragraphsOnScreen"))
    }

    /** The position under (x, y) on a laid-out screen; null if the screen is empty there. */
    suspend fun hitTest(screen: Int, x: Float, y: Float): TextPosition? = call {
        Native.hitTest(handle, screen, x, y).takeIf { it >= 0L }?.let(::TextPosition)
    }

    suspend fun wordAt(pos: TextPosition): TextRange = call {
        EnginePacking.range(nullable(Native.wordAt(handle, pos.packed))) ?: throw failure("wordAt")
    }

    /**
     * The link under (x, y) on a laid-out screen (taps within 24 px
     * count); null when there is none. [Link.Kind.UNSUPPORTED] is a link
     * the engine cannot follow (a script, a missing target): say so.
     */
    suspend fun linkAt(screen: Int, x: Float, y: Float): Link? = call {
        Native.linkAt(handle, screen, x, y)?.let(EngineJson::link)
    }

    suspend fun selectionRects(screen: Int, start: TextPosition, end: TextPosition): List<TextRect> = call {
        EnginePacking.rects(nullable(Native.selectionRects(handle, screen, start.packed, end.packed)) ?: throw failure("selectionRects"))
    }

    suspend fun textBetween(start: TextPosition, end: TextPosition): String = call {
        Native.textBetween(handle, start.packed, end.packed) ?: throw failure("textBetween")
    }

    /** Matches in unit [chapter]. */
    suspend fun search(chapter: Int, query: String): List<TextRange> = call {
        EnginePacking.ranges(nullable(Native.search(handle, chapter, query)) ?: throw failure("search"))
    }

    suspend fun reflowChapterCount(): Int = call { nonNegative(Native.reflowChapterCount(handle), "reflowChapterCount") }

    suspend fun reflowChapterOfPage(page: Int): Int = call {
        nonNegative(Native.reflowChapterOfPage(handle, page), "reflowChapterOfPage")
    }

    /** The reflow position of a PDF position in reflow [chapter]; null if there is none. */
    suspend fun pdfToReflow(chapter: Int, pdfPos: TextPosition): TextPosition? = call {
        Native.pdfToReflow(handle, chapter, pdfPos.packed).takeIf { it >= 0L }?.let(::TextPosition)
    }

    /** The PDF position of a reflow position in [chapter]; null if there is none. */
    suspend fun reflowToPdf(chapter: Int, pos: TextPosition): TextPosition? = call {
        Native.reflowToPdf(handle, chapter, pos.packed).takeIf { it >= 0L }?.let(::TextPosition)
    }

    // --- locators ----------------------------------------------------------

    /** The same place inside the book (past the end becomes the end). */
    suspend fun clampLocator(locator: String): String = call {
        Native.clampLocator(handle, locator) ?: throw failure("clampLocator")
    }

    /** A PDF place in the other view (page place to reflow place and back). */
    suspend fun convertLocator(locator: String): String = call {
        Native.convertLocator(handle, locator) ?: throw failure("convertLocator")
    }

    /** How far through the book a place is, 0 to 1. */
    suspend fun progressOf(locator: String): Double = call {
        val p = Native.progressOf(handle, locator)
        if (p < 0.0) throw failure("progressOf")
        p
    }

    /** The reflowed place at [progress] (0 to 1): the scrubber. */
    suspend fun locatorAtProgress(progress: Double): String = call {
        Native.locatorAtProgress(handle, progress) ?: throw failure("locatorAtProgress")
    }

    /** The unit to lay out to show a reflow place; null for a page place or a bad locator. */
    suspend fun chapterOfLocator(locator: String): Int? = call {
        Native.chapterOfLocator(handle, locator).takeIf { it >= 0 }
    }

    /** Where [screen] of the laid-out unit starts (save this). */
    suspend fun locatorOfScreen(screen: Int): String = call {
        Native.locatorOfScreen(handle, screen) ?: throw failure("locatorOfScreen")
    }

    /** The screen of the laid-out unit showing [locator]; null when another unit shows it ([chapterOfLocator]). */
    suspend fun screenOfLocator(locator: String): Int? = call {
        Native.screenOfLocator(handle, locator).takeIf { it >= 0 }
    }

    // --- ranges ------------------------------------------------------------

    /** The text between two places, across chapters or pages. */
    suspend fun textOfRange(start: String, end: String): String = call {
        Native.textOfRange(handle, start, end) ?: throw failure("textOfRange")
    }

    /**
     * Where a stored quote is now (X11), given the text stored [before] and
     * [after] it; null when it is not in the book or no single place wins.
     * Up to 200 characters of each context are used. Reads the whole
     * book: call it on a second [Book] of the same file, on a background
     * thread, so the reader's book never waits.
     */
    suspend fun findQuote(quote: String, before: String?, after: String?): LocatorRange? = call {
        val json = Native.findQuote(handle, quote, before, after)
        when {
            json != null -> EngineJson.range(json)
            Native.lastErrorKind() == EngineError.NONE -> null
            else -> throw failure("findQuote")
        }
    }

    /** Boxes of a range on [screen] of the laid-out unit (pixels) or on its PDF page (points). */
    suspend fun rectsOfRange(screen: Int, start: String, end: String): List<TextRect> = call {
        EnginePacking.rects(Native.rectsOfRange(handle, screen, start, end) ?: throw failure("rectsOfRange"))
    }

    // --- read aloud --------------------------------------------------------

    /** Up to [count] sentences from [from] on. */
    suspend fun sentences(from: String, count: Int): List<Sentence> = call {
        EngineJson.sentences(Native.sentences(handle, from, count) ?: throw failure("sentences"))
    }

    // --- whole-book search -------------------------------------------------

    /** Starts a search; read its hits with [BookSearch.next]. */
    suspend fun startSearch(query: String): BookSearch = acquireSafely(dispatcher, {
        val id = Native.searchStart(handle, query)
        if (id == 0L) throw failure("searchStart")
        BookSearch(id, this)
    }, { it.cancel() })

    /** The next batch. The engine sets an error for a search it no longer has. */
    internal suspend fun searchNext(id: Long, max: Int): SearchBatch? = call {
        val json = Native.searchNext(id, max)
        when {
            json != null -> EngineJson.searchBatch(json)
            Native.lastErrorKind() == EngineError.NONE -> null
            else -> throw failure("searchNext")
        }
    }

    // --- closing -----------------------------------------------------------

    /**
     * Closes the book after calls already queued; harmless twice. Drops
     * its searches and exports. Prefer [Engine.withBook], which always
     * closes.
     */
    suspend fun close() {
        if (isClosed) return
        withContext(NonCancellable) {
            call {
                if (!isClosed) {
                    isClosed = true
                    Native.close(handle)
                }
            }
        }
    }

    private fun nonNegative(value: Int, call: String): Int {
        if (value < 0) throw failure(call)
        return value
    }

    /**
     * `Native.kt` declares some arrays non-null, but JNI may still hand
     * back null on failure. Seen through this, a null is checked instead
     * of crashing.
     */
    private fun <T : Any> nullable(value: T?): T? = value
}

/**
 * A whole-book search in progress. Hits come in book order, in batches;
 * [next] returns null once the search is done or cancelled.
 */
class BookSearch internal constructor(
    val id: Long,
    private val book: Book,
) {
    @Volatile
    var isDone: Boolean = false
        private set

    /** Up to [max] more hits; null once done or cancelled. */
    suspend fun next(max: Int = 20): SearchBatch? {
        if (isDone) return null
        val batch = try {
            book.searchNext(id, max)
        } catch (e: EngineError) {
            // The engine forgets a search once it is done or cancelled;
            // asking again is an error. A cancel that raced this call
            // just ends the search.
            if (isDone) return null
            throw e
        }
        if (batch == null || batch.done) isDone = true
        return batch
    }

    /** Stops the search; harmless after it is done. Not queued behind the book's calls. */
    fun cancel() {
        isDone = true
        Native.searchCancel(id)
    }
}

/** A PDF export with progress (S14), from [Book.pdfWriteStart]. */
class PdfExport internal constructor(
    val id: Long,
    private val book: Book,
) {
    @Volatile
    var isOver: Boolean = false
        private set

    /** Writes a few more pages: progress 0 to 1; 1 when the file is complete at its path. */
    suspend fun next(): Float {
        check(!isOver) { "the export is over" }
        return try {
            book.pdfWriteNext(id).also { if (it >= 1f) isOver = true }
        } catch (e: EngineError) {
            // The engine deleted the partial file; the export is over.
            isOver = true
            throw e
        }
    }

    /** Stops the export and deletes its partial file; harmless once it is over. */
    suspend fun cancel() {
        if (isOver) return
        isOver = true
        withContext(Dispatchers.IO) { Native.pdfWriteCancel(id) }
    }
}
