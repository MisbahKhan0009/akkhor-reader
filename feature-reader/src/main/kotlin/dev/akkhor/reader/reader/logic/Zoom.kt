package dev.akkhor.reader.reader.logic

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A box in pixels. */
data class Area(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/** The scale that fits a page into a box. */
fun fitScale(pageWidth: Float, pageHeight: Float, width: Float, height: Float): Float =
    if (pageWidth <= 0f || pageHeight <= 0f) 1f else min(width / pageWidth, height / pageHeight)

/** Where something [width] x [height] fits in [box], as large as it goes, in the middle; at the top with [top]. */
fun fitInto(width: Float, height: Float, box: Area, top: Boolean = false): Area {
    val s = fitScale(width, height, box.width, box.height)
    val w = width * s
    val h = height * s
    return Area(box.left + (box.width - w) / 2f, if (top) box.top else box.top + (box.height - h) / 2f, w, h)
}

/** Between [a] (0) and [b] (1). */
fun mix(a: Area, b: Area, t: Float): Area = Area(
    a.left + (b.left - a.left) * t,
    a.top + (b.top - a.top) * t,
    a.width + (b.width - a.width) * t,
    a.height + (b.height - a.height) * t,
)

/** How a zoomed page lies in the view: [scale] times its fitted size, its top left at ([x], [y]). */
data class ZoomState(val scale: Float, val x: Float, val y: Float) {
    companion object {
        const val MAX = 6f
        const val ZOOMED = 1.02f
    }
}

/**
 * [from] after a pinch by [factor] around ([focusX], [focusY]) and a drag
 * by ([panX], [panY]): between fit and 6 times, and never off the page.
 */
fun zoomBy(
    from: ZoomState,
    fit: Area,
    viewWidth: Float,
    viewHeight: Float,
    factor: Float,
    focusX: Float,
    focusY: Float,
    panX: Float,
    panY: Float,
): ZoomState {
    val scale = (from.scale * factor).coerceIn(1f, ZoomState.MAX)
    val by = scale / from.scale
    // The point under the fingers stays under them.
    val x = focusX - (focusX - from.x) * by + panX
    val y = focusY - (focusY - from.y) * by + panY
    return hold(ZoomState(scale, x, y), fit, viewWidth, viewHeight)
}

private fun hold(z: ZoomState, fit: Area, viewWidth: Float, viewHeight: Float): ZoomState {
    if (z.scale <= 1f) return ZoomState(1f, fit.left, fit.top)
    val w = fit.width * z.scale
    val h = fit.height * z.scale
    val x = if (w <= viewWidth) (viewWidth - w) / 2f else z.x.coerceIn(viewWidth - w, 0f)
    val y = if (h <= viewHeight) (viewHeight - h) / 2f else z.y.coerceIn(viewHeight - h, 0f)
    return ZoomState(z.scale, x, y)
}

/** One sharp tile of a zoomed page. */
data class Tile(val column: Int, val row: Int)

/** Which tiles of [tile] pixels a page of [pageWidth] x [pageHeight] pixels needs when its top left is at ([x], [y]) of the view. */
fun tilesInView(pageWidth: Int, pageHeight: Int, x: Float, y: Float, viewWidth: Int, viewHeight: Int, tile: Int): List<Tile> {
    val left = max(0f, -x)
    val top = max(0f, -y)
    val right = min(pageWidth.toFloat(), viewWidth - x)
    val bottom = min(pageHeight.toFloat(), viewHeight - y)
    if (right <= left || bottom <= top) return emptyList()
    val columns = floor(left / tile).toInt() until ceil(right / tile).toInt()
    val rows = floor(top / tile).toInt() until ceil(bottom / tile).toInt()
    // From the middle out: what is looked at gets sharp first.
    val midColumn = (left + right) / 2f / tile - 0.5f
    val midRow = (top + bottom) / 2f / tile - 0.5f
    return rows.flatMap { r -> columns.map { c -> Tile(c, r) } }
        .sortedBy { (it.column - midColumn) * (it.column - midColumn) + (it.row - midRow) * (it.row - midRow) }
}
