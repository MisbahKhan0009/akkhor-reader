package dev.akkhor.reader.reader.logic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One screen of a book: a screen of a reading unit, or a page (screen 0 of unit `page`). */
data class ScreenRef(val unit: Int, val screen: Int)

/** What a draw covered of its bitmap, in pixels. */
data class PixelSize(val width: Int, val height: Int)

/** A screen drawn into a bitmap of the pool. */
class DrawnScreen<B : Any>(
    val ref: ScreenRef,
    /** Screens in its unit. */
    val screens: Int,
    /** Where the screen starts; null when it could not be read. */
    val locator: String?,
    /** 0 to 1. */
    val progress: Double,
    val bitmap: B,
    /** The drawn part of [bitmap]; null when the screen could not be drawn. */
    val size: PixelSize?,
    /** False for the quick small draw that a sharp one replaces. */
    val sharp: Boolean,
)

/** The three screens the reader holds. A null neighbour is not drawn yet, unless the book ends there. */
class PageWindow<B : Any>(
    val previous: DrawnScreen<B>? = null,
    val current: DrawnScreen<B>? = null,
    val next: DrawnScreen<B>? = null,
    val atStart: Boolean = false,
    val atEnd: Boolean = false,
)

/** Why the window changed: the page canvas plays a slide for a turn and none for a jump. */
enum class Move {
    NONE,
    FORWARD,
    BACK,
    JUMP,

    /** A page was owed, and there is none: the book ends here. */
    END,
}

/** What a turn did. */
enum class Turn { MOVED, WAITING, AT_START, AT_END }

/** Where to go. */
sealed interface Target {
    /** A saved place. */
    data class Place(val locator: String) : Target

    /** A known screen. */
    data class Screen(val ref: ScreenRef) : Target
}

/**
 * A book as numbered units of screens: reflowed text, or pages. Calls
 * come one at a time, from [ScreenPager]. Any of them may throw; the
 * pager turns that into a screen that says it could not be read.
 */
interface ScreenSource<B : Any> {
    val unitCount: Int

    /** Whether [draw] can make a quick small draw first. */
    val previews: Boolean get() = false

    /** Screens in [unit]; 0 when it is empty. */
    suspend fun screens(unit: Int): Int

    /**
     * The screen that shows [locator]. When its unit is known but cannot be
     * laid out: that unit's first screen, which then says so. Throws when
     * the place is not in this book.
     */
    suspend fun find(locator: String): ScreenRef

    suspend fun locatorOf(ref: ScreenRef): String

    suspend fun progressOf(locator: String): Double

    /** Draws [ref] into [bitmap]; the size of what was drawn. */
    suspend fun draw(ref: ScreenRef, bitmap: B, preview: Boolean): PixelSize
}

/**
 * Turns pages with three bitmaps. The current screen and both neighbours
 * are kept drawn; a turn moves the window at once and one loop then draws
 * what is missing into the bitmap that became free. A turn asked for
 * before its page is drawn happens as soon as it is.
 *
 * Not thread safe: use it from one thread (the main thread in the app).
 * The source does its slow work elsewhere and suspends meanwhile, so
 * everything that happened during a draw is checked after it ([epoch]).
 */
class ScreenPager<B : Any>(
    private val source: ScreenSource<B>,
    bitmaps: List<B>,
    private val scope: CoroutineScope,
    private val onChange: (PageWindow<B>, Move) -> Unit,
) {
    init {
        require(bitmaps.size == 3) { "the pool is three bitmaps" }
    }

    // The one to draw into next comes first.
    private val pool = ArrayList(bitmaps)

    var window: PageWindow<B> = PageWindow()
        private set

    /**
     * The place the reader is at: where the last turn or jump led. A
     * relayout goes back to it, not to the start of the screen that
     * happened to show it, so the place never drifts.
     */
    var anchor: String? = null
        private set

    /** The last [anchor] that was reached and read. */
    private var reached: String? = null

    /**
     * What shows could not be read, or is not where the jump was meant to
     * go. [anchor] is then still the last good place; nothing is to be
     * saved until a page is read again.
     */
    var isLost: Boolean = false
        private set

    /** Grows with every turn and jump; a draw that began before one is out of date after it. */
    private var epoch = 0
    private var target: Target? = null

    /** The jump asked for last, until its screen shows. */
    private var going: Target? = null

    /** The jump on its way only draws a lost screen again; it stays lost until the reader moves. */
    private var standIn = false
    private var owed = 0
    private var forward = true
    private var job: Job? = null

    /** Goes to [to]; the screen shown now stays until the new one is drawn. The last call wins. */
    fun goTo(to: Target) = go(to, standIn = false)

    /** [standIn]: the same screen again in place of one that could not be shown. Showing it is no arrival. */
    private fun go(to: Target, standIn: Boolean) {
        this.standIn = standIn
        target = to
        going = to
        if (to is Target.Place) anchor = to.locator
        owed = 0
        epoch++
        run()
    }

    /** Lays out and draws everything again at the same place: a new size, font or theme. */
    fun reload() {
        // A jump still on its way wins over the place being left.
        going?.let { return go(it, standIn) }
        val current = window.current
        // An unreadable screen stays, and stays lost: its anchor is somewhere else.
        if (isLost && current != null) return go(Target.Screen(current.ref), standIn = true)
        val to = anchor?.let { Target.Place(it) } ?: current?.let { Target.Screen(it.ref) } ?: return
        goTo(to)
    }

    /**
     * One page forward (+1) or back (-1). A page that is not drawn yet is
     * turned to once it is, unless [owe] is false: scrolling, where the
     * finger may have gone the other way by then.
     */
    fun turn(by: Int, owe: Boolean = true): Turn {
        val w = window
        if (w.current == null || going != null) return Turn.WAITING
        forward = by > 0
        val neighbour = if (by > 0) w.next else w.previous
        if (neighbour != null) {
            shift(by)
            run()
            return Turn.MOVED
        }
        if (by > 0 && w.atEnd) return Turn.AT_END
        if (by < 0 && w.atStart) return Turn.AT_START
        // One page is owed at most: a held arrow must not run on after release.
        if (owe) owed = if (by > 0) 1 else -1
        run()
        return Turn.WAITING
    }

    /** Stops drawing. The window stays as it is. */
    fun stop() {
        job?.cancel()
        epoch++
    }

    private fun shift(by: Int) {
        val w = window
        epoch++
        owed = 0
        window = if (by > 0) {
            PageWindow(previous = w.current, current = w.next, next = null, atStart = false, atEnd = false)
        } else {
            PageWindow(previous = null, current = w.previous, next = w.current, atStart = false, atEnd = false)
        }
        arrived(window.current?.locator)
        onChange(window, if (by > 0) Move.FORWARD else Move.BACK)
    }

    private fun run() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (step()) Unit
        }
    }

    /** Draws one missing thing; false when nothing is missing. */
    private suspend fun step(): Boolean {
        val started = epoch
        val to = target
        if (to != null) {
            target = null
            goNow(to, started)
            return true
        }
        val current = window.current ?: return false
        val needNext = window.next == null && !window.atEnd
        val needPrevious = window.previous == null && !window.atStart
        val by = when {
            owed > 0 && needNext -> 1
            owed < 0 && needPrevious -> -1
            forward && needNext -> 1
            needPrevious -> -1
            needNext -> 1
            else -> return false
        }
        val place = neighbour(current, by)
        if (started != epoch) return true
        if (place == null) {
            val w = window
            window = PageWindow(w.previous, w.current, w.next, w.atStart || by < 0, w.atEnd || by > 0)
            val asked = owed > 0 && by > 0
            owed = 0
            onChange(window, Move.NONE)
            if (asked) onChange(window, Move.END)
            return true
        }
        val drawn = draw(place, free(), preview = false)
        if (started != epoch) return true
        val w = window
        window = if (by > 0) {
            PageWindow(w.previous, w.current, drawn, w.atStart, atEnd = false)
        } else {
            PageWindow(drawn, w.current, w.next, atStart = false, w.atEnd)
        }
        onChange(window, Move.NONE)
        if (owed == by) shift(by)
        return true
    }

    private suspend fun goNow(to: Target, started: Int) {
        var found = true
        val place = try {
            when (to) {
                is Target.Place -> source.find(to.locator)
                is Target.Screen -> to.ref
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            found = false
            ScreenRef(0, 0)
        }
        if (started != epoch) return
        val (ref, count) = settle(place)
        if (started != epoch) return
        if (source.previews) {
            val small = draw(ref, count, free(currentOnly = true), preview = true)
            if (started != epoch) return
            // Broken or not, the sharp draw decides; only a good preview shows.
            if (small.size != null) show(small, Move.JUMP)
        }
        val drawn = draw(ref, count, free(currentOnly = true), preview = false)
        if (started != epoch) return
        going = null
        when {
            !found || standIn || drawn.locator == null -> {
                isLost = true
                anchor = reached ?: anchor
            }
            // The place asked for, not the start of its screen.
            to is Target.Place -> arrived(to.locator)
            else -> arrived(drawn.locator)
        }
        show(drawn, if (window.current?.ref == ref) Move.NONE else Move.JUMP)
    }

    private fun arrived(locator: String?) {
        isLost = locator == null
        if (locator == null) return
        anchor = locator
        reached = locator
    }

    private fun show(drawn: DrawnScreen<B>, move: Move) {
        window.current?.bitmap?.let { old ->
            // Drawn into last of all: the screen may still hold it for a frame.
            pool.removeAll { it === old }
            pool.add(old)
        }
        window = PageWindow(current = drawn)
        onChange(window, move)
    }

    /** [place] with its unit's screens; a screen past the end becomes the last, an empty unit the nearest that has any. */
    private suspend fun settle(place: ScreenRef): Pair<ScreenRef, Int> {
        val unit = place.unit.coerceIn(0, (source.unitCount - 1).coerceAtLeast(0))
        val count = screensOf(unit)
        if (count > 0) return ScreenRef(unit, place.screen.coerceIn(0, count - 1)) to count
        for (u in unit + 1 until source.unitCount) screensOf(u).let { if (it > 0) return ScreenRef(u, 0) to it }
        for (u in unit - 1 downTo 0) screensOf(u).let { if (it > 0) return ScreenRef(u, it - 1) to it }
        return ScreenRef(unit, 0) to 1
    }

    private suspend fun neighbour(from: DrawnScreen<B>, by: Int): Pair<ScreenRef, Int>? {
        val screen = from.ref.screen + by
        if (screen in 0 until from.screens) return ScreenRef(from.ref.unit, screen) to from.screens
        var unit = from.ref.unit + by
        while (unit in 0 until source.unitCount) {
            val count = screensOf(unit)
            if (count > 0) return ScreenRef(unit, if (by > 0) 0 else count - 1) to count
            unit += by
        }
        return null
    }

    /** Screens of [unit]; a unit that cannot be laid out is one screen that says so. */
    private suspend fun screensOf(unit: Int): Int = try {
        source.screens(unit)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        1
    }

    private suspend fun draw(place: Pair<ScreenRef, Int>, bitmap: B, preview: Boolean) = draw(place.first, place.second, bitmap, preview)

    private suspend fun draw(ref: ScreenRef, count: Int, bitmap: B, preview: Boolean): DrawnScreen<B> {
        val near = if (source.unitCount > 1) ref.unit.toDouble() / source.unitCount else 0.0
        // Drawn first: that is what the reader waits for, and for reflowed
        // text it also lays out the unit the locator needs. Each part may
        // fail alone: a page whose place in the book is not known still shows.
        val size = orNull { source.draw(ref, bitmap, preview) }
        val locator = orNull { source.locatorOf(ref) }
        val progress = locator?.let { l -> orNull { source.progressOf(l) } } ?: near
        return DrawnScreen(ref, count, locator, progress, bitmap, size, sharp = !preview)
    }

    private suspend fun <T> orNull(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** A bitmap that is not in the window; it goes to the end of the line. */
    private fun free(currentOnly: Boolean = false): B {
        if (currentOnly && (window.previous != null || window.next != null)) {
            window = PageWindow(current = window.current)
            onChange(window, Move.NONE)
        }
        val used = listOfNotNull(window.previous?.bitmap, window.current?.bitmap, window.next?.bitmap)
        val i = pool.indexOfFirst { b -> used.none { it === b } }
        check(i >= 0) { "no free bitmap" }
        return pool.removeAt(i).also { pool.add(it) }
    }
}
