package dev.akkhor.reader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnginePackingTest {
    @Test
    fun drawnSize() {
        assertEquals(DrawnSize(600, 900), DrawnSize.unpack((600L shl 32) or 900L))
        assertEquals(DrawnSize(4000, 3000), DrawnSize.unpack((4000L shl 32) or 3000L))
        assertNull(DrawnSize.unpack(0L))
        assertNull(DrawnSize.unpack(-1L))
    }

    @Test
    fun textPositions() {
        val p = TextPosition.of(12, 340)
        assertEquals(12, p.major)
        assertEquals(340, p.offset)
        assertEquals((12L shl 32) or 340L, p.packed)
        assertTrue(TextPosition.of(3, 900) < TextPosition.of(4, 0))
        assertTrue(TextPosition.of(4, 1) > TextPosition.of(4, 0))
    }

    @Test
    fun rects() {
        val r = EnginePacking.rects(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f))
        assertEquals(listOf(TextRect(1f, 2f, 3f, 4f), TextRect(5f, 6f, 7f, 8f)), r)
        assertTrue(EnginePacking.rects(FloatArray(0)).isEmpty())
    }

    @Test
    fun ranges() {
        val a = TextPosition.of(7, 0)
        val b = TextPosition.of(7, 12)
        assertEquals(listOf(TextRange(a, b)), EnginePacking.ranges(longArrayOf(a.packed, b.packed)))
    }

    @Test
    fun oneRange() {
        val a = TextPosition.of(2, 5)
        val b = TextPosition.of(2, 9)
        assertEquals(TextRange(a, b), EnginePacking.range(longArrayOf(a.packed, b.packed)))
        assertNull(EnginePacking.range(longArrayOf(a.packed)))
        assertNull(EnginePacking.range(null))
    }

    @Test
    fun boxes() {
        val box = Box(10f, 20f, 110f, 70f)
        assertEquals(100f, box.width, 0f)
        assertEquals(50f, box.height, 0f)
        assertTrue(box.contains(10f, 20f))
        assertTrue(!box.contains(110f, 50f))
    }

    @Test
    fun formats() {
        assertEquals(BookFormat.MOBI, BookFormat.ofCode(3))
        assertNull(BookFormat.ofCode(-1))
        assertNull(BookFormat.ofId("kfx"))
        assertNull(BookFormat.ofId(null))
        assertTrue(BookFormat.PDF.isPageBook)
        assertTrue(BookFormat.CBZ.isPageBook)
        assertTrue(!BookFormat.EPUB.isPageBook)
    }
}
