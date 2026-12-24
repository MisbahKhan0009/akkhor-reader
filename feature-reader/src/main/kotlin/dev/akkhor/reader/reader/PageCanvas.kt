package dev.akkhor.reader.reader

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.reader.logic.Area
import dev.akkhor.reader.reader.logic.DrawnScreen
import dev.akkhor.reader.reader.logic.Move
import dev.akkhor.reader.reader.logic.ScrollPlace
import dev.akkhor.reader.reader.logic.TapZone
import dev.akkhor.reader.reader.logic.Tile
import dev.akkhor.reader.reader.logic.Turn
import dev.akkhor.reader.reader.logic.ZoomState
import dev.akkhor.reader.reader.logic.dragTurns
import dev.akkhor.reader.reader.logic.fitInto
import dev.akkhor.reader.reader.logic.mix
import dev.akkhor.reader.reader.logic.tapZone
import dev.akkhor.reader.reader.logic.tilesInView
import dev.akkhor.reader.reader.logic.zoomBy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How a turn shows: a slide, a fade (Remove animations), or at once (a held arrow). */
internal enum class TurnStyle { SLIDE, FADE, CUT }

/**
 * Where the pages lie while one turns. The session moves its window
 * first and tells [moved]; the offset is then a whole page off and
 * springs back to nothing, so a second turn can begin at any moment.
 * Below zero the current page is on its way out to the left; above zero
 * the previous page lies over the current one.
 */
internal class PageSlide(private val scope: CoroutineScope) {
    var offset by mutableFloatStateOf(0f)
        private set

    /** The page before the turn, over the new one: 1 to 0. */
    var fade by mutableFloatStateOf(0f)
        private set
    var fadeForward = true
        private set
    var width = 1f

    /** Scroll mode (R05). [scroll] is what the canvas watches. */
    private val place = ScrollPlace(1f)
    var scroll by mutableFloatStateOf(0f)
        private set
    var pitch: Float
        get() = place.pitch
        set(value) {
            place.pitch = value
        }
    var scrolling = false

    var style = TurnStyle.SLIDE
    private var speed = 0f
    private var job: Job? = null

    fun moved(move: Move) {
        when (move) {
            Move.NONE, Move.END -> return
            Move.JUMP -> {
                job?.cancel()
                offset = 0f
                place.reset()
                scroll = 0f
                fade = 0f
            }
            Move.FORWARD, Move.BACK -> {
                if (scrolling) return
                job?.cancel()
                val forward = move == Move.FORWARD
                when (style) {
                    TurnStyle.CUT -> {
                        offset = 0f
                        fade = 0f
                    }
                    TurnStyle.FADE -> {
                        offset = 0f
                        fadeForward = forward
                        fade = 1f
                        job = scope.launch { animate(1f, 0f, animationSpec = AkSprings.fade(220)) { v, _ -> fade = v } }
                    }
                    TurnStyle.SLIDE -> {
                        fade = 0f
                        offset = (offset + if (forward) width else -width).coerceIn(-width, width)
                        settle()
                    }
                }
            }
        }
    }

    fun drag(to: Float) {
        job?.cancel()
        fade = 0f
        offset = to.coerceIn(-width, width)
    }

    /** Springs back to the page that is there, keeping the finger's speed. */
    fun settle(velocity: Float = speed) {
        speed = 0f
        job?.cancel()
        job = scope.launch { animate(offset, 0f, velocity, AkSprings.Snappy.spec(0.5f)) { v, _ -> offset = v } }
    }

    /** The speed the next turn starts with (a swipe). */
    fun startWith(velocity: Float) {
        speed = velocity
    }

    // --- scroll mode ----------------------------------------------------------

    /** Moves the text by [dy]; screens change as they pass. False when it met an end or a screen not drawn yet. */
    fun scrollBy(dy: Float, turn: (Int) -> Turn, atEnd: () -> Boolean): Boolean {
        val free = place.move(dy, turn, atEnd())
        scroll = place.offset
        return free
    }

    fun fling(velocity: Float, turn: (Int) -> Turn, atEnd: () -> Boolean) {
        job?.cancel()
        job = scope.launch {
            var last = 0f
            AnimationState(initialValue = 0f, initialVelocity = velocity).animateDecay(exponentialDecay(frictionMultiplier = 1.2f)) {
                val step = value - last
                last = value
                if (!scrollBy(step, turn, atEnd)) cancelAnimation()
            }
        }
    }

    fun stop() {
        job?.cancel()
    }
}

/** A pinched page (R06): its place in the view, and the sharp tiles over the fitted draw. */
internal class PageZoom(private val tilePx: Int) {
    /** Null while the page fits. */
    var state by mutableStateOf<ZoomState?>(null)
        private set
    val tiles = mutableStateMapOf<Tile, Bitmap>()
    var tileScale by mutableFloatStateOf(1f)
        private set
    private var tilePage = -1
    private var tileTheme = -1
    private val spare = ArrayList<Bitmap>()

    val tile: Int get() = tilePx

    fun change(fit: Area, width: Float, height: Float, factor: Float, focus: Offset, pan: Offset) {
        val from = state ?: ZoomState(1f, fit.left, fit.top)
        val to = zoomBy(from, fit, width, height, factor, focus.x, focus.y, pan.x, pan.y)
        state = if (to.scale <= 1f) null else to
    }

    /** Back to the fitted page at once; the tiles' memory goes with it. */
    fun reset() {
        state = null
        tiles.clear()
        spare.clear()
        tilePage = -1
    }

    private companion object {
        const val MAX_SPARE = 4
    }

    /** After a pinch: a page left just above fit goes back to fit. */
    fun finish() {
        if ((state?.scale ?: 1f) < ZoomState.ZOOMED) reset()
    }

    /** Draws the tiles in view, the middle first. Tiles that left it are drawn into again. */
    suspend fun sharpen(page: Int, theme: Int, fit: Area, width: Int, height: Int, draw: suspend (Int, Float, Int, Int, Bitmap) -> Boolean) {
        val z = state ?: return
        if (page != tilePage || z.scale != tileScale || theme != tileTheme) {
            spare += tiles.values
            tiles.clear()
            tilePage = page
            tileScale = z.scale
            tileTheme = theme
        }
        val wanted = tilesInView((fit.width * z.scale).toInt(), (fit.height * z.scale).toInt(), z.x, z.y, width, height, tilePx)
        (tiles.keys - wanted.toSet()).forEach { t -> tiles.remove(t)?.let { spare += it } }
        for (t in wanted) {
            if (t in tiles) continue
            val into = if (spare.isEmpty()) Bitmap.createBitmap(tilePx, tilePx, Bitmap.Config.ARGB_8888) else spare.removeAt(0)
            var drawn = false
            try {
                drawn = draw(page, z.scale, t.column * tilePx, t.row * tilePx, into)
            } finally {
                if (drawn) tiles[t] = into else spare += into
            }
        }
        // A pan needs a few to draw into; the rest is memory for nothing.
        while (spare.size > MAX_SPARE) spare.removeAt(spare.size - 1)
    }
}

/** Where the page canvas and the controls meet, in pixels. */
internal class PageLayout(val frame: ReaderFrame) {
    /** The page is cut here while the controls show (R02: 740 of 844). */
    val clip: Float = (frame.height - frame.insetBottom - frame.px(80f)).toFloat()

    fun immersive(w: Int, h: Int): Area = fitInto(
        w.toFloat(),
        h.toFloat(),
        Area(frame.px(8f).toFloat(), (frame.insetTop + frame.px(8f)).toFloat(), frame.pageWidth.toFloat(), frame.pageHeight.toFloat()),
    )

    /**
     * R06: x 14 to 340 of 390, in the middle between the top bar and the
     * bottom row. That is the middle of the page without controls too, so
     * it gets smaller where it is and does not jump up.
     */
    fun withControls(w: Int, h: Int): Area {
        val top = (frame.insetTop + frame.px(68f)).toFloat()
        return fitInto(w.toFloat(), h.toFloat(), Area(frame.px(14f).toFloat(), top, (frame.width - frame.px(64f)).toFloat(), clip - top - frame.px(8f)))
    }
}

private class Brushes {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    val from = Rect()
    val to = RectF()
}

/**
 * The page (R01, R02, R06): three drawn screens, moved, receded and faded
 * in the draw phase only, so a turn neither recomposes nor allocates
 * bitmaps. [controls] is 0 immersive to 1 with the controls.
 */
@Composable
internal fun PageCanvas(
    session: ReaderSession,
    slide: PageSlide,
    zoom: PageZoom,
    scrollMode: Boolean,
    controls: () -> Float,
    onTap: (TapZone) -> Unit,
    onPinch: () -> Unit,
    onPastEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tools = remember { Brushes() }
    val tap by rememberUpdatedState(onTap)
    val pinch by rememberUpdatedState(onPinch)
    val pastEnd by rememberUpdatedState(onPastEnd)

    // Sharp tiles follow once a pinch or a drag rests.
    LaunchedEffect(session, zoom) {
        snapshotFlow { Triple(zoom.state, session.shot?.window?.current?.ref, session.look.pageTheme) }.collectLatest { (z, ref, theme) ->
            val shot = session.shot
            val size = shot?.window?.current?.size
            if (z == null || ref == null || size == null || !shot.pages) return@collectLatest
            delay(120)
            val fit = PageLayout(shot.frame).immersive(size.width, size.height)
            zoom.sharpen(ref.unit, theme.hashCode(), fit, shot.frame.width, shot.frame.height, session::drawTile)
        }
    }

    Spacer(
        modifier
            .fillMaxSize()
            .drawBehind {
                val shot = session.shot ?: return@drawBehind
                drawShot(shot, slide, zoom, scrollMode && !shot.pages, controls(), tools)
            }
            .pointerInput(session, scrollMode) {
                val slop = viewConfiguration.touchSlop
                val flick = 700.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (scrollMode) slide.stop()
                    val speed = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var way = Way.UNDECIDED
                    var last = down.position
                    var over = 0f
                    val scrolls = scrollMode && session.shot?.pages == false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val fingers = event.changes.filter { it.pressed }
                        val shot = session.shot
                        val size = shot?.window?.current?.size
                        if (fingers.size >= 2 && shot != null && shot.pages && size != null) {
                            if (way != Way.PINCH) {
                                way = Way.PINCH
                                slide.settle(0f)
                                pinch()
                            }
                            val fit = PageLayout(shot.frame).immersive(size.width, size.height)
                            zoom.change(fit, shot.frame.width.toFloat(), shot.frame.height.toFloat(), event.calculateZoom(), event.calculateCentroid(useCurrent = false), event.calculatePan())
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val finger = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        if (finger.pressed) {
                            speed.addPosition(finger.uptimeMillis, finger.position)
                            last = finger.position
                        }
                        val moved = last - down.position
                        if (way == Way.UNDECIDED && moved.getDistance() > slop) {
                            way = when {
                                zoom.state != null -> Way.PAN
                                scrolls -> if (abs(moved.y) > abs(moved.x)) Way.SCROLL else Way.NOTHING
                                abs(moved.x) > abs(moved.y) -> Way.DRAG
                                else -> Way.NOTHING
                            }
                        }
                        when (way) {
                            Way.DRAG -> {
                                val dx = moved.x - if (moved.x > 0f) slop else -slop
                                val w = session.shot?.window
                                // Nothing on that side: the page gives a little and stays.
                                val held = (dx < 0f && w?.next == null) || (dx > 0f && w?.previous == null)
                                slide.drag(if (held) dx * 0.2f else dx)
                                finger.consume()
                            }
                            Way.PAN -> if (shot != null && size != null) {
                                val fit = PageLayout(shot.frame).immersive(size.width, size.height)
                                zoom.change(fit, shot.frame.width.toFloat(), shot.frame.height.toFloat(), 1f, Offset.Zero, finger.positionChange())
                                finger.consume()
                            }
                            Way.SCROLL -> {
                                val dy = finger.positionChange().y
                                if (!slide.scrollBy(dy, { by -> session.turn(by, owe = false) }) { session.shot?.window?.atEnd == true } && dy < 0f) over -= dy
                                finger.consume()
                            }
                            else -> Unit
                        }
                        if (fingers.isEmpty()) break
                    }
                    when (way) {
                        Way.UNDECIDED -> tap(tapZone(down.position.x, size.width.toFloat()))
                        Way.DRAG -> {
                            val vx = speed.calculateVelocity().x
                            val by = dragTurns(slide.offset, vx, size.width.toFloat(), flick)
                            slide.startWith(vx)
                            if (by == 0 || session.turn(by) != Turn.MOVED) slide.settle(if (by == 0) vx else 0f)
                        }
                        Way.PINCH -> zoom.finish()
                        Way.SCROLL ->
                            if (over > 64.dp.toPx() && session.shot?.window?.atEnd == true) {
                                pastEnd()
                            } else {
                                slide.fling(speed.calculateVelocity().y, { by -> session.turn(by, owe = false) }) { session.shot?.window?.atEnd == true }
                            }
                        else -> Unit
                    }
                }
            },
    )
}

private enum class Way { UNDECIDED, DRAG, PINCH, PAN, SCROLL, NOTHING }

private fun DrawScope.drawShot(shot: Shot, slide: PageSlide, zoom: PageZoom, scrolls: Boolean, t: Float, tools: Brushes) {
    val layout = PageLayout(shot.frame)
    val ground = if (shot.pages) shot.theme.pageViewGround else shot.theme.page
    val w = shot.window
    val current = w.current ?: return
    drawRect(ground)
    if (scrolls) {
        val pitch = (shot.frame.textHeight - 2 * shot.frame.px(ReaderFrame.PAD)).toFloat()
        slide.pitch = pitch
        val y = slide.scroll
        // Lines pass under the status bar's fade at the top and the fade at the bottom, never past the text frame.
        recede(shot, layout, t) {
            clipRect(top = shot.frame.textTop.toFloat(), bottom = (shot.frame.textTop + shot.frame.textHeight).toFloat()) {
                text(shot, current, 0f, y, tools)
                if (y < 0f) w.next?.let { text(shot, it, 0f, y + pitch, tools) }
            }
            // Lines come and go through the page's colour (R05), never cut in half.
            val top = shot.frame.textTop.toFloat()
            val bottom = top + shot.frame.textHeight
            // At rest the first line stands clear, and the last screen ends as it is.
            val band = 28.dp.toPx()
            if (y < 0f) soften(ground, top, band, fromTop = true, alpha = (-y / band).coerceAtMost(1f))
            if (!w.atEnd) soften(ground, bottom - 64.dp.toPx(), 64.dp.toPx(), fromTop = false)
        }
        if (t > 0f) foot(ground, layout, t)
        return
    }
    slide.width = size.width
    val x = slide.offset
    when {
        x < 0f -> {
            w.next?.let { page(shot, layout, it, 0.3f * (size.width + x), t, null, ground, tools) }
            page(shot, layout, current, x, t, null, ground, tools, over = true)
        }
        x > 0f && w.previous != null -> {
            page(shot, layout, current, 0.3f * x, t, null, ground, tools)
            page(shot, layout, w.previous, x - size.width, t, null, ground, tools, over = true)
        }
        else -> page(shot, layout, current, x * 0.3f, t, zoom, ground, tools)
    }
    if (slide.fade > 0f) {
        val old = if (slide.fadeForward) w.previous else w.next
        if (old != null) {
            tools.paint.alpha = (slide.fade * 255).toInt()
            content(shot, layout, old, 0f, t, null, tools)
            tools.paint.alpha = 255
        }
    }
    if (t > 0f && !shot.pages) foot(ground, layout, t)
}

/** The last lines fade into the page above the bottom row, so no word lies under it (R02). */
private fun DrawScope.foot(ground: Color, layout: PageLayout, t: Float) {
    val alpha = t.coerceIn(0f, 1f)
    soften(ground, layout.clip - 24.dp.toPx(), 24.dp.toPx(), fromTop = false, alpha)
    drawRect(ground, topLeft = Offset(0f, layout.clip), size = Size(size.width, size.height - layout.clip), alpha = alpha)
}

/** A band where the page's colour comes in over the lines: strongest at its top, or at its bottom. */
private fun DrawScope.soften(ground: Color, y: Float, height: Float, fromTop: Boolean, alpha: Float = 1f) {
    val clear = ground.copy(alpha = 0f)
    drawRect(
        Brush.verticalGradient(listOf(if (fromTop) ground else clear, if (fromTop) clear else ground), startY = y, endY = y + height),
        topLeft = Offset(0f, y),
        size = Size(size.width, height),
        alpha = alpha,
    )
}

/** One page with its ground, [x] pixels aside; [over] another it casts a soft edge. */
private fun DrawScope.page(
    shot: Shot,
    layout: PageLayout,
    screen: DrawnScreen<Bitmap>,
    x: Float,
    t: Float,
    zoom: PageZoom?,
    ground: Color,
    tools: Brushes,
    over: Boolean = false,
) {
    if (over) {
        drawRect(ground, topLeft = Offset(x, 0f), size = size)
        val edge = 14.dp.toPx()
        drawRect(
            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent), startX = x + size.width, endX = x + size.width + edge),
            topLeft = Offset(x + size.width, 0f),
            size = Size(edge, size.height),
        )
    }
    content(shot, layout, screen, x, t, zoom, tools)
}

private fun DrawScope.content(shot: Shot, layout: PageLayout, screen: DrawnScreen<Bitmap>, x: Float, t: Float, zoom: PageZoom?, tools: Brushes) {
    val drawn = screen.size ?: return
    if (screen.bitmap.isRecycled) return
    if (!shot.pages) {
        recede(shot, layout, t) { text(shot, screen, x, 0f, tools) }
        return
    }
    val z = zoom?.state
    val fit = layout.immersive(drawn.width, drawn.height)
    val at = if (z != null) Area(z.x, z.y, fit.width * z.scale, fit.height * z.scale) else mix(fit, layout.withControls(drawn.width, drawn.height), t)
    tools.from.set(0, 0, drawn.width, drawn.height)
    tools.to.set(at.left + x, at.top, at.right + x, at.bottom)
    if (shot.original) {
        val line = 0.5.dp.toPx()
        drawRect(Color.Black.copy(alpha = 0.14f), topLeft = Offset(tools.to.left - line, tools.to.top - line), size = Size(at.width + 2 * line, at.height + 3 * line))
    }
    val canvas = drawContext.canvas.nativeCanvas
    canvas.drawBitmap(screen.bitmap, tools.from, tools.to, tools.paint)
    if (z == null || zoom.tiles.isEmpty()) return
    val by = z.scale / zoom.tileScale
    clipRect(at.left, at.top, at.right, at.bottom) {
        zoom.tiles.forEach { (tile, bitmap) ->
            val side = zoom.tile * by
            val left = at.left + tile.column * side
            val top = at.top + tile.row * side
            tools.to.set(left, top, left + side, top + side)
            drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null, tools.to, tools.paint)
        }
    }
}

private fun DrawScope.text(shot: Shot, screen: DrawnScreen<Bitmap>, x: Float, y: Float, tools: Brushes) {
    if (screen.size == null || screen.bitmap.isRecycled) return
    drawContext.canvas.nativeCanvas.drawBitmap(screen.bitmap, shot.frame.textLeft + x, shot.frame.textTop + y, tools.paint)
}

/** R02: with the controls the page is 0.928 of its size and 46 dp lower; the text is never laid out again. */
private inline fun DrawScope.recede(shot: Shot, layout: PageLayout, t: Float, draw: DrawScope.() -> Unit) {
    if (t == 0f) {
        draw()
        return
    }
    val s = 1f - 0.072f * t
    withTransform({
        translate(0f, 46f * shot.frame.density * t)
        scale(s, s, Offset.Zero)
    }) { draw() }
}
