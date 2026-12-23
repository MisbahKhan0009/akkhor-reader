package dev.akkhor.reader.reader

import android.graphics.Bitmap
import dev.akkhor.reader.engine.Book
import dev.akkhor.reader.engine.EngineError
import dev.akkhor.reader.engine.LayoutOptions
import dev.akkhor.reader.engine.PageSize
import dev.akkhor.reader.reader.logic.PixelSize
import dev.akkhor.reader.reader.logic.ScreenRef
import dev.akkhor.reader.reader.logic.ScreenSource
import dev.akkhor.reader.reader.logic.fitScale

/**
 * Reflowed text. The engine keeps one unit laid out per open book, so a
 * draw from another unit lays that one out first.
 */
internal class FlowSource(
    private val book: Book,
    override val unitCount: Int,
    private val width: Int,
    private val height: Int,
    private var options: LayoutOptions,
    private var theme: Int,
) : ScreenSource<Bitmap> {
    private var laidUnit = -1
    private var laidScreens = 0

    /** A new look; true when words may move. */
    fun look(options: LayoutOptions, theme: Int): Boolean {
        val moves = options != this.options
        if (moves) laidUnit = -1
        this.options = options
        this.theme = theme
        return moves
    }

    override suspend fun screens(unit: Int): Int {
        if (unit != laidUnit) {
            laidUnit = -1
            val with = options
            val n = book.layoutChapter(unit, width, height, with)
            laidScreens = n
            // The look may have changed while this ran.
            if (with == options) laidUnit = unit
            return n
        }
        return laidScreens
    }

    override suspend fun find(locator: String): ScreenRef {
        val place = if (isPagePlace(locator)) book.convertLocator(locator) else locator
        val unit = book.chapterOfLocator(place) ?: throw NoSuchElementException("not a place in this book")
        try {
            screens(unit)
        } catch (_: EngineError) {
            // The unit is known; its screen will say it cannot be read.
            return ScreenRef(unit, 0)
        }
        return ScreenRef(unit, book.screenOfLocator(place) ?: 0)
    }

    override suspend fun locatorOf(ref: ScreenRef): String {
        screens(ref.unit)
        return book.locatorOfScreen(ref.screen)
    }

    override suspend fun progressOf(locator: String): Double = book.progressOf(locator)

    override suspend fun draw(ref: ScreenRef, bitmap: Bitmap, preview: Boolean): PixelSize {
        screens(ref.unit)
        book.renderFlowPage(ref.screen, bitmap, theme)
        return PixelSize(width, height)
    }
}

/** The pages of a PDF or a comic, each fitted into [width] x [height]. */
internal class PageSource(
    private val book: Book,
    override val unitCount: Int,
    private val width: Int,
    private val height: Int,
    private var theme: Int,
) : ScreenSource<Bitmap> {
    private val sizes = HashMap<Int, PageSize>()

    override val previews: Boolean get() = true

    fun look(theme: Int) {
        this.theme = theme
    }

    val themeCode: Int get() = theme

    suspend fun pageSize(page: Int): PageSize = sizes[page] ?: book.pageSize(page).also { sizes[page] = it }

    /** Pixels per point of [page] when it fits the frame. */
    suspend fun scaleOf(page: Int): Float = pageSize(page).let { fitScale(it.width, it.height, width.toFloat(), height.toFloat()) }

    override suspend fun screens(unit: Int): Int = 1

    override suspend fun find(locator: String): ScreenRef {
        val place = if (isPagePlace(locator)) locator else book.convertLocator(locator)
        return ScreenRef(pageOf(place) ?: throw NoSuchElementException("not a page"), 0)
    }

    override suspend fun locatorOf(ref: ScreenRef): String = pagePlace(ref.unit)

    /** By pages, not asked of the engine, which would read the page's whole text for it. */
    override suspend fun progressOf(locator: String): Double = (pageOf(locator) ?: 0).toDouble() / unitCount.coerceAtLeast(1)

    override suspend fun draw(ref: ScreenRef, bitmap: Bitmap, preview: Boolean): PixelSize {
        val page = pageSize(ref.unit)
        val scale = fitScale(page.width, page.height, width.toFloat(), height.toFloat()) * if (preview) PREVIEW else 1f
        val w = (page.width * scale).toInt().coerceIn(1, width)
        val h = (page.height * scale).toInt().coerceIn(1, height)
        // The same memory at the page's own shape: nothing is allocated per turn.
        bitmap.reconfigure(w, h, Bitmap.Config.ARGB_8888)
        book.renderPageTile(ref.unit, scale, 0, 0, bitmap, theme)
        return PixelSize(w, h)
    }

    private companion object {
        /** A quarter of the scale is a sixteenth of the work. */
        const val PREVIEW = 0.25f
    }
}

private val PAGE_PLACE = Regex("^akkhor:1/p(\\d+)(/|$)")

/** Whether a locator names a page (PDF, comic) and not a place in reflowed text. */
internal fun isPagePlace(locator: String): Boolean = PAGE_PLACE.containsMatchIn(locator)

internal fun pageOf(locator: String): Int? = PAGE_PLACE.find(locator)?.groupValues?.get(1)?.toIntOrNull()

internal fun pagePlace(page: Int): String = "akkhor:1/p$page/o0"
