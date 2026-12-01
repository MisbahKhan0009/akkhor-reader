package dev.akkhor.reader.data.library

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookShelfEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLogicTest {
    private var nextId = 1L

    private fun book(
        title: String,
        format: String = "epub",
        status: String = BookStatus.NEW,
        progress: Double = 0.0,
        authors: String? = null,
        opened: Long? = null,
        added: Long = 0,
    ) = BookEntity(
        id = nextId++, path = "/b/${nextId}", name = "$title.$format", folder = "b", format = format,
        size = 1, mtime = 1, title = title, authors = authors, status = status, progress = progress,
        openedAt = opened, addedAt = added,
    )

    @Test
    fun indicFoldingIgnoresJoinersAndUnifiesNukta() {
        // Devanagari: precomposed qa (U+0958) and ka + nukta match.
        assertEquals(LibraryLogic.fold("क़"), LibraryLogic.fold("क़"))
        // Bengali: rra (U+09DC) and dda + nukta match; so does yya (U+09DF).
        assertEquals(LibraryLogic.fold("ড়"), LibraryLogic.fold("ড়"))
        assertEquals(LibraryLogic.fold("য়"), LibraryLogic.fold("য়"))
        // ZWJ and ZWNJ do not count.
        assertEquals(LibraryLogic.fold("ক্‍ষ"), LibraryLogic.fold("ক্ষ"))
        assertEquals(LibraryLogic.fold("র‌্য"), LibraryLogic.fold("র্য"))
        assertEquals("pather", LibraryLogic.fold(" Pather "))
    }

    @Test
    fun searchMatchesTitlesAuthorsAndNames() {
        val b = book("পড়ুয়া", authors = "Rabindranath Tagore")
        assertTrue(LibraryLogic.matches(b, "পড়ু"))
        assertTrue(LibraryLogic.matches(b, "tagore"))
        assertTrue(LibraryLogic.matches(b, ""))
        assertFalse(LibraryLogic.matches(b, "gorky"))
    }

    @Test
    fun sortOrders() {
        val a = book("Banana", opened = 5, added = 1, progress = 0.2, authors = "Zed")
        val b = book("apple", opened = null, added = 3, progress = 0.9, authors = "Amy")
        val c = book("Cherry", opened = 9, added = 2, progress = 0.5)
        val all = listOf(a, b, c)
        assertEquals(listOf(c, a, b), LibraryLogic.sort(all, SortOrder.RECENT))
        assertEquals(listOf(b, a, c), LibraryLogic.sort(all, SortOrder.TITLE))
        assertEquals(listOf(b, a, c), LibraryLogic.sort(all, SortOrder.AUTHOR))
        assertEquals(listOf(b, c, a), LibraryLogic.sort(all, SortOrder.ADDED))
        assertEquals(listOf(b, c, a), LibraryLogic.sort(all, SortOrder.PROGRESS))
    }

    @Test
    fun filterCountsIgnoreTheirOwnSection() {
        val p1 = book("p1", format = "pdf", status = BookStatus.READING)
        val p2 = book("p2", format = "pdf", status = BookStatus.FINISHED)
        val e1 = book("e1", format = "epub", status = BookStatus.READING)
        val all = listOf(p1, p2, e1)
        val filter = LibraryFilter(formats = setOf("pdf"), statuses = setOf(BookStatus.READING))
        assertEquals(listOf(p1), LibraryLogic.filter(all, filter, emptyList()))
        val counts = LibraryLogic.counts(all, filter, emptyList())
        // Formats counted among reading books; statuses among PDFs.
        assertEquals(mapOf("pdf" to 1, "epub" to 1), counts.formats)
        assertEquals(mapOf(BookStatus.READING to 1, BookStatus.FINISHED to 1), counts.statuses)
        val shelf = LibraryFilter(shelfId = 7)
        assertEquals(listOf(e1), LibraryLogic.filter(all, shelf, listOf(BookShelfEntity(e1.id, 7))))
    }

    @Test
    fun cardLabels() {
        val words = LibraryLogic.LabelWords(new = "New", finished = "Finished")
        assertEquals("New", LibraryLogic.label(book("a"), words, "en"))
        assertEquals("Finished", LibraryLogic.label(book("a", status = BookStatus.FINISHED), words, "en"))
        assertEquals("48%", LibraryLogic.label(book("a", status = BookStatus.READING, progress = 0.48), words, "en"))
        assertEquals("PDF · 48%", LibraryLogic.label(book("a", format = "pdf", status = BookStatus.READING, progress = 0.48), words, "en"))
        assertEquals("TXT · New", LibraryLogic.label(book("a", format = "txt"), words, "en"))
        assertEquals("৪৮%", LibraryLogic.label(book("a", status = BookStatus.READING, progress = 0.48), words, "bn"))
    }

    @Test
    fun digitsFollowTheInterfaceLanguage() {
        assertEquals("১২৩ বই", LibraryLogic.digits("123 বই", "bn"))
        assertEquals("४५", LibraryLogic.digits("45", "hi"))
        assertEquals("45", LibraryLogic.digits("45", "en"))
    }

    @Test
    fun heroIsTheBookReadLast() {
        assertNull(LibraryLogic.hero(listOf(book("a"))))
        val r = book("r", status = BookStatus.READING, opened = 5)
        val f = book("f", status = BookStatus.FINISHED, opened = 9)
        assertEquals(r, LibraryLogic.hero(listOf(r, f, book("n"))))
    }
}
