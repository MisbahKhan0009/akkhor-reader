package dev.akkhor.reader.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageLayoutTest {
    @Test
    fun withTheControlsAPageGetsSmallerWhereItIs() {
        // A Pixel 6: 1080 x 2400 at 2.625, and an A4 page.
        val frame = ReaderFrame(1080, 2400, 2.625f, 126, 63)
        val layout = PageLayout(frame)
        val a = layout.immersive(595, 842)
        val b = layout.withControls(595, 842)
        assertTrue(b.width < a.width && b.width > a.width * 0.85f)
        assertEquals(a.top + a.height / 2, b.top + b.height / 2, 12 * frame.density)
        // Clear of the top bar and of the bottom row.
        assertTrue(b.top >= frame.insetTop + 56 * frame.density && b.bottom <= layout.clip)
    }
}
