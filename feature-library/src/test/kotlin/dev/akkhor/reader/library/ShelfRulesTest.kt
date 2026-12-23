package dev.akkhor.reader.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfRulesTest {
    // Of books 1, 2, 3: shelf 10 holds one, 11 all, 12 none.
    private val checks = ShelfChecks(setOf(1, 2, 3), mapOf(10L to setOf(1L, 9L), 11L to setOf(1L, 2L, 3L)), listOf(10, 11, 12))

    @Test
    fun aMixedShelfStartsAsSome() {
        assertEquals(mapOf(10L to ShelfCheck.SOME, 11L to ShelfCheck.ALL, 12L to ShelfCheck.NONE), checks.start)
        assertEquals(1, checks.held[10])
    }

    @Test
    fun untouchedShelvesStayAsTheyAre() {
        assertTrue(checks.toAdd(checks.start).isEmpty())
        assertTrue(checks.toRemove(checks.start).isEmpty())
    }

    @Test
    fun tapsGoRoundAndOnlyChangesAreWritten() {
        var now = checks.start
        fun tap(s: Long) { now = now + (s to checks.next(s, now.getValue(s))) }
        tap(10); tap(12)
        assertEquals(listOf(10L, 12L), checks.toAdd(now))
        tap(10); tap(11); tap(12)
        assertTrue(checks.toAdd(now).isEmpty())
        assertEquals(listOf(10L, 11L), checks.toRemove(now))
        // A third tap brings the mixed shelf back to how it was.
        tap(10); tap(11)
        assertEquals(checks.start, now)
    }

    @Test
    fun aDragTakesPlacesPastHalfARow() {
        val h = { _: Long -> 100f }
        var d = DragOrder(listOf(1, 2, 3, 4), 1, 0f)
        d = d.moved(40f, h)
        assertEquals(listOf(1L, 2L, 3L, 4L), d.ids)
        d = d.moved(20f, h)
        assertEquals(listOf(2L, 1L, 3L, 4L), d.ids)
        assertEquals(-40f, d.offset, 0.01f)
        // One long move passes several rows, and the end holds the row.
        d = d.moved(500f, h)
        assertEquals(listOf(2L, 3L, 4L, 1L), d.ids)
        assertEquals(0f, d.offset, 0.01f)
        d = d.moved(-1000f, h)
        assertEquals(listOf(1L, 2L, 3L, 4L), d.ids)
    }

    @Test
    fun aRowNotMeasuredYetIsNotPassed() {
        val d = DragOrder(listOf(1, 2), 1, 0f).moved(500f) { 0f }
        assertEquals(listOf(1L, 2L), d.ids)
    }

    @Test
    fun movesForTalkBack() {
        assertEquals(listOf(2L, 1L, 3L), movedBy(listOf(1, 2, 3), 1, 1))
        assertEquals(listOf(1L, 3L, 2L), movedBy(listOf(1, 2, 3), 3, -1))
        assertNull(movedBy(listOf(1, 2, 3), 3, 1))
        assertNull(movedBy(listOf(1, 2, 3), 7, 1))
    }
}
