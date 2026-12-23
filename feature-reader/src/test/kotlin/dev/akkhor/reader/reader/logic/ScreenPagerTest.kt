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

        /** When set, looking at a unit waits here. */
        var slow: CompletableDeferred<Unit>? = null

        override suspend fun screens(unit: Int): Int {
            slow?.await()
            if (unit in broken) error("unit $unit is damaged")
            return counts[unit]
        }

        // "u/t": place t tenths into unit u.
        override suspend fun find(locator: String): ScreenRef {
            val (u, t) = locator.split('/').map { it.toInt() }
            if (u in broken) return ScreenRef(u, 0)
            return ScreenRef(u, t * counts[u] / 1000)
        }

        override suspend fun locatorOf(ref: ScreenRef) = if (ref.unit in broken) error("not laid out") else "${ref.unit}/${(ref.screen * 1000 + counts[ref.unit] - 1) / counts[ref.unit]}"

        var noProgress = false

        override suspend fun progressOf(locator: String): Double {
            if (noProgress) error("no progress")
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
        assertTrue(p.isLost)
        assertEquals(Turn.MOVED, p.turn(1))
        assertFalse(p.isLost)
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
        assertTrue(p.window.atStart)
        // Shown, but not taken for the reader's place until a page is turned.
        assertTrue(p.isLost)
        assertEquals("nonsense", p.anchor)
        p.turn(1)
        assertFalse(p.isLost)
        assertEquals("1/334", p.anchor)
    }

    @Test
    fun aJumpToAnUnreadableUnitShowsItAndKeepsTheOldPlace() {
        val book = FakeBook(listOf(4, 6, 4)).apply { broken += 1 }
        val p = pager(book)
        p.goTo(Target.Place("2/300"))
        p.goTo(Target.Place("1/500"))
        // The unit asked for, not the start of the book.
        assertEquals(ScreenRef(1, 0), p.window.current!!.ref)
        assertNull(p.window.current!!.size)
        assertTrue(p.isLost)
        assertEquals("2/300", p.anchor)
        // A new size while it shows: still there, and still nothing to save.
        p.reload()
        assertEquals(ScreenRef(1, 0), p.window.current!!.ref)
        assertTrue(p.isLost)
        // Repaired by nothing, but the reader can go on.
        p.turn(1)
        assertEquals("2:0", p.shows)
        assertEquals("2/0", p.anchor)
    }

    @Test
    fun aPlaceThatIsNotInTheBookKeepsTheOldOne() {
        val p = pager(FakeBook(listOf(4, 4)))
        p.goTo(Target.Place("1/500"))
        p.goTo(Target.Place("nonsense"))
        assertTrue(p.isLost)
        assertEquals("1/500", p.anchor)
    }

    @Test
    fun aRelayoutOfAStandInPageDoesNotMakeItThePlace() {
        val book = FakeBook(listOf(4, 4))
        val p = pager(book)
        // A PDF page with no readable text, asked for in Reflow: page 1 stands in.
        p.goTo(Target.Place("no such text"))
        assertEquals("0:0", p.shows)
        assertTrue(p.isLost)
        // A new text size, then dark mode, then two at once while the first still draws.
        book.counts = listOf(6, 6)
        p.reload()
        p.reload()
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        p.reload()
        p.reload()
        book.gate = null
        gate.complete(Unit)
        assertEquals("0:0", p.shows)
        assertTrue(p.isLost)
        assertEquals("no such text", p.anchor)
        // The reader moves: now it is a place.
        assertEquals(Turn.MOVED, p.turn(1))
        assertFalse(p.isLost)
        assertEquals("0/167", p.anchor)
    }

    @Test
    fun aJumpAwayFromAStandInPageIsAPlaceAgain() {
        val p = pager(FakeBook(listOf(4, 4)))
        p.goTo(Target.Place("1/500"))
        p.goTo(Target.Place("no such text"))
        p.reload()
        assertTrue(p.isLost)
        assertEquals("1/500", p.anchor)
        p.goTo(Target.Screen(ScreenRef(0, 0)))
        assertFalse(p.isLost)
        assertEquals("0/0", p.anchor)
    }

    @Test
    fun aFailedProgressDoesNotLoseAGoodPage() {
        val book = FakeBook(listOf(1, 1, 1, 1)).apply { noProgress = true }
        val p = pager(book)
        p.goTo(Target.Place("2/0"))
        assertEquals("2:0", p.shows)
        assertNotNull(p.window.current!!.size)
        assertEquals(0.5, p.window.current!!.progress, 1e-9)
        assertFalse(p.isLost)
    }

    @Test
    fun aNewWindowSizeDuringOpeningKeepsTheSavedPlace() {
        val book = FakeBook(listOf(10, 10))
        val start = StartPlace("1/700")
        // The window's size comes, and again before anything was drawn.
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        val first = pager(book)
        first.goTo(start.target(null))
        first.stop()
        val second = pager(book)
        second.goTo(start.target(null))
        book.gate = null
        gate.complete(Unit)
        assertEquals("1:7", second.shows)
        assertEquals("1/700", second.anchor)
        // Once shown, the pager's own place counts, not the saved one.
        start.shown()
        second.turn(1)
        assertEquals(Target.Place("1/800"), start.target(second.anchor))
        assertEquals(Target.Screen(ScreenRef(0, 0)), StartPlace(null).target(null))
    }

    @Test
    fun scrollingNeverSkipsAScreenThatWasNotDrawnInTime() {
        val book = FakeBook(listOf(8))
        val p = pager(book)
        p.goTo(Target.Place("0/0"))
        val s = ScrollPlace(100f)
        val turn = { by: Int -> p.turn(by, owe = false) }
        assertTrue(s.move(-60f, turn, false))
        val gate = CompletableDeferred<Unit>()
        book.gate = gate
        // Past the first screen: the second is there, the third is still being drawn.
        assertTrue(s.move(-60f, turn, false))
        assertEquals("0:1", p.shows)
        assertEquals(-20f, s.offset)
        // A fling meets the screen that is not there yet: it stops at its edge.
        assertFalse(s.move(-300f, turn, false))
        assertEquals(-100f, s.offset)
        book.gate = null
        gate.complete(Unit)
        // The draw lands and nothing jumps: no turn was owed.
        assertEquals("0:1", p.shows)
        assertEquals(-100f, s.offset)
        assertTrue(s.move(-10f, turn, false))
        assertEquals("0:2", p.shows)
        assertEquals(-10f, s.offset)
        // And back over the edge.
        assertTrue(s.move(30f, turn, false))
        assertEquals("0:1", p.shows)
        assertEquals(-80f, s.offset)
        // The ends hold.
        assertFalse(s.move(-5f, turn, true))
        assertEquals(0f, s.offset)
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
    fun aTurnOwedAtTheLastPageSaysThatTheBookEnds() {
        val book = FakeBook(listOf(2, 0, 0))
        val p = pager(book)
        val gate = CompletableDeferred<Unit>()
        p.goTo(Target.Place("0/0"))
        moves.clear()
        // The end is found out late: the empty units are slow to look at.
        book.slow = gate
        p.turn(1)
        assertEquals(Turn.WAITING, p.turn(1))
        book.slow = null
        gate.complete(Unit)
        assertEquals(listOf(Move.FORWARD, Move.END), moves)
        assertEquals("0:1", p.shows)
        assertEquals(Turn.AT_END, p.turn(1))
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
