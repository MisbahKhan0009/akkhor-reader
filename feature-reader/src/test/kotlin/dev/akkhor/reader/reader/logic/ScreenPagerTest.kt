package dev.akkhor.reader.reader.logic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pager against a fake book: units of so many screens, a place every tenth of a unit. */
@OptIn(ExperimentalCoroutinesApi::class)
class ScreenPagerTest {
    private class Sheet(val name: Int) {
        var shows: String = ""
    }

    private class FakeBook(var counts: List<Int>) : ScreenSource<Sheet> {
        override val unitCount get() = counts.size
        override var previews = false
        val broken = mutableSetOf<Int>()
        val brokenPages = mutableSetOf<ScreenRef>()
        var draws = 0
        val drawnInto = mutableSetOf<Int>()

        /** When set, every draw waits here. */
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun screens(unit: Int): Int {
            if (unit in broken) error("unit $unit is damaged")
            return counts[unit]
        }

        // "u/t": place t tenths into unit u.
        override suspend fun find(locator: String): ScreenRef {
            val (u, t) = locator.split('/').map { it.toInt() }
            return ScreenRef(u, t * counts[u] / 1000)
        }

        override suspend fun locatorOf(ref: ScreenRef) = "${ref.unit}/${(ref.screen * 1000 + counts[ref.unit] - 1) / counts[ref.unit]}"

        override suspend fun progressOf(locator: String): Double {
            val (u, t) = locator.split('/').map { it.toInt() }
            return (u + t / 1000.0) / counts.size
        }

        override suspend fun draw(ref: ScreenRef, bitmap: Sheet, preview: Boolean): PixelSize {
            gate?.await()
            if (ref.unit in broken || ref in brokenPages) error("cannot draw")
            draws++
            drawnInto += bitmap.name
            bitmap.shows = "${ref.unit}:${ref.screen}" + if (preview) "~" else ""
            return PixelSize(1, 1)
        }
    }

    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val moves = mutableListOf<Move>()

    private fun pager(book: FakeBook) = ScreenPager(book, List(3) { Sheet(it) }, scope) { _, move ->
        if (move != Move.NONE) moves += move
    }

    private val ScreenPager<Sheet>.shows get() = window.current?.bitmap?.shows

    @After
    fun stop() = scope.cancel()

    @Test
    fun opensAtAPlaceWithBothNeighboursDrawn() {
        val p = pager(FakeBook(listOf(3, 4)))
        p.goTo(Target.Place("1/500"))
        assertEquals("1:2", p.shows)
        assertEquals("1:1", p.window.previous?.bitmap?.shows)
        assertEquals("1:3", p.window.next?.bitmap?.shows)
        assertEquals("1/500", p.anchor)
        assertEquals(listOf(Move.JUMP), moves)
    }

    @Test
    fun readsTheWholeBookAndBackAcrossUnitsInThreeBitmaps() {
        val book = FakeBook(listOf(2, 0, 1, 3))
        val p = pager(book)
        p.goTo(Target.Place("0/0"))
        val seen = mutableListOf(p.shows)
        while (p.turn(1) == Turn.MOVED) seen += p.shows
        assertEquals(listOf("0:0", "0:1", "2:0", "3:0", "3:1", "3:2"), seen)
        assertEquals(Turn.AT_END, p.turn(1))
        assertEquals("3:2", p.shows)
        val back = mutableListOf<String?>()
        while (p.turn(-1) == Turn.MOVED) back += p.shows
        assertEquals(listOf("3:1", "3:0", "2:0", "0:1", "0:0"), back)
        assertEquals(Turn.AT_START, p.turn(-1))
        assertEquals(setOf(0, 1, 2), book.drawnInto)
    }

    @Test
    fun aTurnBeforeThePageIsDrawnHappensOnceItIs() {
        val book = FakeBook(listOf(5))
        val p = pager(book)
        p.goTo(Target.Place("0/0"))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        assertEquals(Turn.MOVED, p.turn(1))
        // Three more while the draw waits: one page is owed, not three.
        repeat(3) { assertEquals(Turn.WAITING, p.turn(1)) }
        assertEquals("0:1", p.shows)
        book.gate = null
        gate.complete(Unit)
        assertEquals("0:2", p.shows)
        assertEquals("0:3", p.window.next?.bitmap?.shows)
    }

    @Test
    fun aDrawOvertakenByATurnBackIsDropped() {
        val book = FakeBook(listOf(6))
        val p = pager(book)
        p.goTo(Target.Screen(ScreenRef(0, 2)))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        p.turn(1) // starts drawing 0:4
        p.turn(-1)
        p.turn(-1).let { assertEquals(Turn.WAITING, it) }
        book.gate = null
        gate.complete(Unit)
        assertEquals("0:1", p.shows)
        assertEquals("0:0", p.window.previous?.bitmap?.shows)
        assertEquals("0:2", p.window.next?.bitmap?.shows)
    }

    @Test
    fun theShownBitmapIsNeverDrawnInto() {
        val book = FakeBook(listOf(9))
        val p = pager(book)
        p.goTo(Target.Screen(ScreenRef(0, 4)))
        val shown = p.window.current!!.bitmap
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        p.goTo(Target.Screen(ScreenRef(0, 8)))
        assertSame(shown, p.window.current!!.bitmap)
        assertEquals("0:4", shown.shows)
        book.gate = null
        gate.complete(Unit)
        assertEquals("0:4", shown.shows)
        assertEquals("0:8", p.shows)
        assertTrue(p.window.atEnd)
    }

    @Test
    fun aNewLayoutKeepsThePlaceAndNeverDrifts() {
        val book = FakeBook(listOf(10, 10))
        val p = pager(book)
        p.goTo(Target.Screen(ScreenRef(1, 7)))
        assertEquals("1/700", p.anchor)
        for (n in listOf(3, 40, 2, 7, 1, 10)) {
            book.counts = listOf(n, n)
            p.reload()
            assertEquals("1/700", p.anchor)
            assertEquals("1:${700 * n / 1000}", p.shows)
        }
        assertEquals("1:7", p.shows)
    }

    @Test
    fun aRelayoutDuringAJumpGoesWhereTheJumpWent() {
        val book = FakeBook(listOf(10))
        val p = pager(book)
        p.goTo(Target.Screen(ScreenRef(0, 1)))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        p.goTo(Target.Screen(ScreenRef(0, 6)))
        p.reload()
        book.gate = null
        gate.complete(Unit)
        assertEquals("0:6", p.shows)
        assertEquals("0/600", p.anchor)
    }

    @Test
    fun theLastOfManyJumpsWins() {
        val book = FakeBook(List(20) { 1 })
        val p = pager(book)
        p.goTo(Target.Place("0/0"))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        val before = book.draws
        for (u in 1..15) p.goTo(Target.Screen(ScreenRef(u, 0)))
        book.gate = null
        gate.complete(Unit)
        assertEquals("15:0", p.shows)
        // The draw that was running, the last jump and its two neighbours.
        assertTrue("${book.draws - before} draws", book.draws - before <= 4)
    }

    @Test
    fun aBrokenUnitIsOneScreenThatSaysSoAndReadingGoesOn() {
        val book = FakeBook(listOf(2, 4, 2)).apply { broken += 1 }
        val p = pager(book)
        p.goTo(Target.Screen(ScreenRef(0, 1)))
        assertEquals(Turn.MOVED, p.turn(1))
        assertNull(p.window.current!!.size)
        assertNull(p.window.current!!.locator)
        // The place kept is the last good one.
        assertEquals("0/500", p.anchor)
        assertEquals(Turn.MOVED, p.turn(1))
        assertEquals("2:0", p.shows)
        assertEquals("2/0", p.anchor)
    }

    @Test
    fun aBrokenPageDoesNotStopTheBook() {
        val book = FakeBook(listOf(1, 1, 1)).apply { brokenPages += ScreenRef(1, 0) }
        val p = pager(book)
        p.goTo(Target.Place("1/0"))
        assertNotNull(p.window.current)
        assertNull(p.window.current!!.size)
        assertEquals("2:0", p.window.next?.bitmap?.shows)
    }

    @Test
    fun aBadPlaceOpensTheStart() {
        val p = pager(FakeBook(listOf(0, 3)))
        p.goTo(Target.Place("nonsense"))
        assertEquals("1:0", p.shows)
        assertEquals("1/0", p.anchor)
        assertTrue(p.window.atStart)
    }

    @Test
    fun aPreviewShowsFirstThenTheSharpPageWithoutASecondJump() {
        val book = FakeBook(listOf(1, 1, 1)).apply { previews = true }
        val shown = mutableListOf<Pair<String, Move>>()
        val p = ScreenPager(book, List(3) { Sheet(it) }, scope) { w, m -> w.current?.let { shown += it.bitmap.shows to m } }
        p.goTo(Target.Place("1/0"))
        assertEquals("1:0~" to Move.JUMP, shown.first())
        assertEquals("1:0" to Move.NONE, shown.first { !it.first.endsWith("~") })
        assertTrue(p.window.current!!.sharp)
        assertEquals("2:0", p.window.next?.bitmap?.shows)
    }

    @Test
    fun aBookOfOneScreenHasBothEnds() {
        val p = pager(FakeBook(listOf(1)))
        p.goTo(Target.Place("0/0"))
        assertEquals(Turn.AT_END, p.turn(1))
        assertEquals(Turn.AT_START, p.turn(-1))
    }

    @Test
    fun nothingIsDrawnAfterStop() {
        val book = FakeBook(listOf(5))
        val p = pager(book)
        p.goTo(Target.Place("0/0"))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        p.turn(1)
        val before = book.draws
        p.stop()
        gate.complete(Unit)
        assertEquals(before, book.draws)
        assertFalse(p.window.atEnd)
    }
}
