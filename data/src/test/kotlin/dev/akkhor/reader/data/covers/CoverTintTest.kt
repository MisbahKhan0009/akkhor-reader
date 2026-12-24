package dev.akkhor.reader.data.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTintTest {
    @Test
    fun whiteTextReadsOnEveryTint() {
        val colours = listOf(0xFFFFFFFF, 0xFFFFFF00, 0xFF00FFFF, 0xFF808080, 0xFF102030, 0xFFFF8800).map { it.toInt() }
        for (c in colours) {
            val t = CoverTint.readable(c)
            assertTrue("tint of %08x".format(c), CoverTint.contrastWithWhite(t) >= CoverTint.MIN_CONTRAST)
        }
    }

    @Test
    fun aDarkColourIsKept() {
        val dark = 0xFF102030.toInt()
        assertEquals(dark, CoverTint.readable(dark))
    }

    @Test
    fun theLowerThirdDecides() {
        // Top two thirds white, lower third dark blue.
        val w = 30
        val h = 30
        val px = IntArray(w * h) { i -> if (i / w < 20) 0xFFFFFFFF.toInt() else 0xFF000080.toInt() }
        val t = CoverTint.fromPixels(px, w, h)
        assertEquals(0xFF000080.toInt(), t)
    }

    @Test
    fun theSameTitleGivesTheSameTint() {
        assertEquals(CoverTint.fromTitle("পথের পাঁচালী"), CoverTint.fromTitle("পথের পাঁচালী"))
        for (ink in CoverTint.INKS) assertTrue(CoverTint.contrastWithWhite(ink) >= CoverTint.MIN_CONTRAST)
        // Every ink is used.
        assertEquals(CoverTint.INKS.toSet(), (1..100).map { CoverTint.fromTitle("Book $it") }.toSet())
    }
}
