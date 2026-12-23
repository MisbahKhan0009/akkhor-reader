package dev.akkhor.reader.reader.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test
    fun tapZonesAre28And44And28Percent() {
        assertEquals(TapZone.PREVIOUS, tapZone(0f, 1000f))
        assertEquals(TapZone.PREVIOUS, tapZone(279f, 1000f))
        assertEquals(TapZone.CENTRE, tapZone(280f, 1000f))
        assertEquals(TapZone.CENTRE, tapZone(719f, 1000f))
        assertEquals(TapZone.NEXT, tapZone(720f, 1000f))
        assertEquals(TapZone.CENTRE, tapZone(5f, 0f))
    }

    @Test
    fun aHeldArrowStartsSlowAndRisesToTwelveASecond() {
        assertEquals(2.5, HoldRepeat.rate(400), 1e-6)
        assertEquals(12.0, HoldRepeat.rate(3000), 1e-6)
        assertEquals(12.0, HoldRepeat.rate(60_000), 1e-6)
        assertEquals(2.5 + 9.5 * 0.25, HoldRepeat.rate(1700), 1e-6)
        assertEquals(400, HoldRepeat.waitMs(0))
        assertEquals(150, HoldRepeat.waitMs(250))
        assertEquals(400, HoldRepeat.waitMs(400))
        assertEquals(83, HoldRepeat.waitMs(5000))
    }

    @Test
    fun aDragTurnsAfterAThirdOrWithAFlick() {
        assertEquals(0, dragTurns(-200f, 0f, 1000f, 500f))
        assertEquals(1, dragTurns(-400f, 0f, 1000f, 500f))
        assertEquals(-1, dragTurns(400f, 0f, 1000f, 500f))
        assertEquals(1, dragTurns(-50f, -900f, 1000f, 500f))
        // Flicked back at the end: stays.
        assertEquals(0, dragTurns(-600f, 900f, 1000f, 500f))
        assertEquals(0, dragTurns(0f, -900f, 1000f, 500f))
    }

    @Test
    fun pageNumbersRunAcrossUnitsBothWays() {
        val n = PageNumbers(intArrayOf(3, 0, 2, 5))
        assertEquals(10, n.total)
        assertEquals(1, n.pageOf(ScreenRef(0, 0)))
        assertEquals(4, n.pageOf(ScreenRef(2, 0)))
        assertEquals(10, n.pageOf(ScreenRef(3, 4)))
        for (page in 1..10) assertEquals(page, n.pageOf(n.refOf(page)))
        assertEquals(ScreenRef(2, 0), n.refOf(4))
        assertEquals(ScreenRef(0, 0), n.refOf(-3))
        assertEquals(ScreenRef(3, 4), n.refOf(99))
        assertEquals(ScreenRef(1, 0), PageNumbers(intArrayOf(0, 2)).refOf(1))
    }

    @Test
    fun storedCountsAreUsedOnlyWhenTheyFit() {
        val n = PageNumbers(intArrayOf(3, 0, 2))
        assertEquals("3,0,2", n.encode())
        assertEquals(5, PageNumbers.decode("3,0,2", 3)!!.total)
        assertNull(PageNumbers.decode("3,0,2", 4))
        assertNull(PageNumbers.decode("3,x,2", 3))
        assertNull(PageNumbers.decode("3,-1,2", 3))
        assertNull(PageNumbers.decode("", 3))
        assertNull(PageNumbers.decode(null, 3))
    }

    @Test
    fun aStoredLayoutCountKeepsWhereChaptersStart() {
        val c = LayoutCount(PageNumbers(intArrayOf(3, 5)), listOf(ScreenRef(0, 0), ScreenRef(1, 2)))
        assertEquals("3,5|0:0,1:2", c.encode())
        val back = LayoutCount.decode(c.encode(), units = 2, entries = 2)!!
        assertEquals(6, back.numbers.pageOf(back.chapters[1]))
        assertEquals(0, LayoutCount.decode("3,5|", 2, 0)!!.chapters.size)
        assertNull(LayoutCount.decode("3,5|0:0", 2, 2))
        assertNull(LayoutCount.decode("3,5|0:0,1", 2, 2))
        assertNull(LayoutCount.decode("3,5", 2, 0))
        assertNull(LayoutCount.decode(null, 2, 0))
    }

    @Test
    fun anythingThatMovesWordsChangesTheLayoutKey() {
        val key = layoutKey(800, 1200, "{}", "0.1.0 (abc)")
        assertEquals(key, layoutKey(800, 1200, "{}", "0.1.0 (abc)"))
        assertFalse(key == layoutKey(801, 1200, "{}", "0.1.0 (abc)"))
        assertFalse(key == layoutKey(800, 1200, "{\"text_size\":50.0}", "0.1.0 (abc)"))
        assertFalse(key == layoutKey(800, 1200, "{}", "0.1.0 (abd)"))
    }

    @Test
    fun typedNumbersReadThreeKindsOfDigits() {
        assertEquals(120, typedNumber("120"))
        assertEquals(120, typedNumber(" ১২০ "))
        assertEquals(120, typedNumber("१२०"))
        assertEquals(45, typedNumber("45%"))
        assertNull(typedNumber(""))
        assertNull(typedNumber("12a"))
        assertNull(typedNumber("-4"))
        assertNull(typedNumber("99999999999"))
    }

    @Test
    fun minutesLeftNeverSaysZero() {
        assertEquals(1, minutesLeft(0.50, 0.501, 10_000))
        assertEquals(5, minutesLeft(0.0, 0.5, 12_000))
        assertNull(minutesLeft(0.5, 0.5, 12_000))
        assertNull(minutesLeft(0.0, 0.5, null))
    }

    private fun chapters(n: Int, level: Int = 0) = List(n) { Chapter("Chapter ${it + 1}", level, "c$it", it.toDouble() / n) }

    @Test
    fun theCurrentChapterIsTheLastOneBegun() {
        val c = Chapters(chapters(4))
        assertEquals(0, c.indexAt(0.0))
        assertEquals(1, c.indexAt(0.25))
        assertEquals(1, c.indexAt(0.49))
        assertEquals(3, c.indexAt(1.0))
        assertEquals(0.5, c.endOf(0.3), 1e-9)
        assertEquals(1.0, c.endOf(0.9), 1e-9)
        assertEquals(-1, Chapters(emptyList()).indexAt(0.4))
        assertNull(Chapters(emptyList()).chapterAt(0.4))
        assertEquals(-1, Chapters(listOf(Chapter("One", 0, "a", 0.2))).indexAt(0.1))
    }

    @Test
    fun aBookTitleAloneAtTheTopIsNotTheOnlyKnot() {
        val c = Chapters(listOf(Chapter("The Book", 0, "a", 0.0)) + chapters(5, level = 1))
        assertEquals(6, c.knots.size)
        val nested = Chapters(chapters(3) + Chapter("Part", 1, "p", 0.9))
        assertEquals(3, nested.knots.size)
    }

    @Test
    fun manyChaptersAreDenseAndNearOnesSnap() {
        assertTrue(Chapters(chapters(158)).isDense(540f))
        assertFalse(Chapters(chapters(12)).isDense(540f))
        assertEquals("c1", Chapters(chapters(4)).snap(0.255, 0.01)?.locator)
        assertNull(Chapters(chapters(4)).snap(0.3, 0.01))
        assertEquals("28", Chapters.shortLabel("Chapter 28"))
        assertEquals("১২", Chapters.shortLabel("১২. হাট"))
        assertNull(Chapters.shortLabel("Preface"))
    }

    @Test
    fun aPageFitsItsBox() {
        val a = fitInto(600f, 800f, Area(0f, 0f, 1200f, 2000f))
        assertEquals(Area(0f, 200f, 1200f, 1600f), a)
        assertEquals(0f, fitInto(600f, 800f, Area(0f, 0f, 1200f, 2000f), top = true).top)
        val wide = fitInto(800f, 400f, Area(10f, 10f, 400f, 400f))
        assertEquals(400f, wide.width)
        assertEquals(200f, wide.height)
    }

    @Test
    fun aPinchKeepsThePointUnderTheFingersAndStopsAtTheEdges() {
        val fit = Area(0f, 500f, 1000f, 1000f)
        val z = zoomBy(ZoomState(1f, 0f, 500f), fit, 1000f, 2000f, 2f, 300f, 900f, 0f, 0f)
        assertEquals(2f, z.scale)
        // The page point under the focus: (300, 400) of 1000, now at twice that.
        assertEquals(300f, z.x + 600f, 0.01f)
        val far = zoomBy(z, fit, 1000f, 2000f, 1f, 0f, 0f, 5000f, 5000f)
        assertEquals(0f, far.x)
        assertEquals(0f, far.y)
        val max = zoomBy(z, fit, 1000f, 2000f, 99f, 0f, 0f, 0f, 0f)
        assertEquals(6f, max.scale)
        val out = zoomBy(z, fit, 1000f, 2000f, 0.1f, 0f, 0f, 0f, 0f)
        assertEquals(ZoomState(1f, 0f, 500f), out)
    }

    @Test
    fun tilesCoverWhatShowsAndNoMore() {
        // A page of 2000 x 3000 at -700, -100 in a view of 1000 x 1000, tiles of 500.
        val t = tilesInView(2000, 3000, -700f, -100f, 1000, 1000, 500)
        assertEquals(setOf(1, 2, 3), t.map { it.column }.toSet())
        assertEquals(setOf(0, 1, 2), t.map { it.row }.toSet())
        assertEquals(9, t.size)
        assertEquals(Tile(2, 1), t.first())
        assertTrue(tilesInView(100, 100, 2000f, 0f, 1000, 1000, 500).isEmpty())
        // A page smaller than one tile.
        assertEquals(listOf(Tile(0, 0)), tilesInView(300, 300, 350f, 350f, 1000, 1000, 500))
    }
}
