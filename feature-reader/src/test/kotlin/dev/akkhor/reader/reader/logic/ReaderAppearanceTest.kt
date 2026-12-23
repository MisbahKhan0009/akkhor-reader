package dev.akkhor.reader.reader.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderAppearanceTest {
    @Test
    fun jsonKeepsEveryField() {
        val a = ReaderAppearance(
            theme = "sepia", pageTheme = "night", size = 24, spacing = Spacing.LOOSE, margins = Margins.WIDE,
            font = BookFont.SANS, justify = true, turn = PageTurnStyle.SCROLL, label = PageLabel.PERCENT,
            lockRotation = true, reflow = true,
        )
        assertEquals(a, ReaderAppearance.fromJson(a.toJson()))
        assertEquals(ReaderAppearance(), ReaderAppearance.fromJson(ReaderAppearance().toJson()))
    }

    @Test
    fun unknownValuesTakeDefaults() {
        assertEquals(ReaderAppearance(size = 32), ReaderAppearance.fromJson("""{"size":99,"font":"comic","label":7,"later":true}"""))
        assertNull(ReaderAppearance.fromJson(null))
        assertNull(ReaderAppearance.fromJson("not json"))
    }

    @Test
    fun theNextBookStartsWithTheLookButNotTheLock() {
        val a = ReaderAppearance(size = 22, lockRotation = true, reflow = true)
        assertEquals(ReaderAppearance(size = 22), a.forNextBook())
    }
}
