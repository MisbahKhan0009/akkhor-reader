package dev.akkhor.reader.data.library

import dev.akkhor.reader.data.db.AutoShelf
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
import org.junit.Assert.assertEquals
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

    private fun index(vararg books: BookEntity) = LibraryLogic.Index().update(books.toList())

    private fun List<LibraryLogic.IndexedBook>.books() = map { it.book }

    @Test
    fun searchMatchesTitlesAuthorsAndNames() {
        val b = book("পড়ুয়া", authors = "Rabindranath Tagore")
        val other = book("Mother", authors = "Maxim Gorky")
        val all = index(b, other)
        assertEquals(listOf(b), LibraryLogic.search(all, "পড়ু").books())
        assertEquals(listOf(b), LibraryLogic.search(all, " TAGORE").books())
        assertEquals(listOf(other), LibraryLogic.search(all, "mother.epub").books())
        assertEquals(2, LibraryLogic.search(all, "").size)
        assertTrue(LibraryLogic.search(all, "homer").isEmpty())
    }

    @Test
    fun sortOrders() {
        val a = book("Banana", opened = 5, added = 1, progress = 0.2, authors = "Zed")
        val b = book("apple", opened = null, added = 3, progress = 0.9, authors = "Amy")
        val c = book("Cherry", opened = 9, added = 2, progress = 0.5)
        val all = index(a, b, c)
        assertEquals(listOf(c, a, b), LibraryLogic.sort(all, SortOrder.RECENT).books())
        assertEquals(listOf(b, a, c), LibraryLogic.sort(all, SortOrder.TITLE).books())
        assertEquals(listOf(b, a, c), LibraryLogic.sort(all, SortOrder.AUTHOR).books())
        assertEquals(listOf(b, c, a), LibraryLogic.sort(all, SortOrder.ADDED).books())
        assertEquals(listOf(b, c, a), LibraryLogic.sort(all, SortOrder.PROGRESS).books())
    }

    @Test
    fun aBookIsFoldedOnceUntilItsTextChanges() {
        val a = book("A")
        val b = book("B")
        val index = LibraryLogic.Index()
        index.update(listOf(a, b))
        assertEquals(2, index.folded)
        // A new place in the book is not new text.
        val read = a.copy(progress = 0.5, status = BookStatus.READING)
        assertEquals(listOf(read, b), index.update(listOf(read, b)).books())
        assertEquals(2, index.folded)
        val renamed = b.copy(title = "Z")
        val found = LibraryLogic.search(index.update(listOf(read, renamed)), "z")
        assertEquals(listOf(renamed), found.books())
        assertEquals(3, index.folded)
    }

    @Test
    fun filterCountsIgnoreTheirOwnSection() {
        val p1 = book("p1", format = "pdf", status = BookStatus.READING)
        val p2 = book("p2", format = "pdf", status = BookStatus.FINISHED)
        val e1 = book("e1", format = "epub", status = BookStatus.READING)
        val all = index(p1, p2, e1)
        val filter = LibraryFilter(formats = setOf("pdf"), statuses = setOf(BookStatus.READING))
        assertEquals(listOf(p1), LibraryLogic.filter(all, filter, null).books())
        val counts = LibraryLogic.counts(all, filter, null)
        // Formats counted among reading books; statuses among PDFs.
        assertEquals(mapOf("pdf" to 1, "epub" to 1), counts.formats)
        assertEquals(mapOf(BookStatus.READING to 1, BookStatus.FINISHED to 1), counts.statuses)
    }

    @Test
    fun shelvesHoldTheirBooks() {
        val p1 = book("p1", format = "pdf", status = BookStatus.READING, opened = 3)
        val p2 = book("p2", format = "pdf", status = BookStatus.FINISHED, opened = 4)
        val e1 = book("e1")
        val all = index(p1, p2, e1)
        fun shelf(id: Long, auto: String?) = ShelfCount(id, "s", id.toInt(), auto, enabled = true, count = 0)
        val shelves = listOf(
            shelf(1, AutoShelf.UNFINISHED), shelf(2, AutoShelf.FINISHED), shelf(3, AutoShelf.format("pdf")),
            shelf(4, AutoShelf.RECENT), shelf(7, null),
        )
        fun on(id: Long?) = LibraryLogic.filter(all, LibraryFilter(shelfId = id), LibraryLogic.shelfRule(id, shelves, mapOf(7L to setOf(e1.id)))).books()
        assertEquals(listOf(p1), on(1))
        assertEquals(listOf(p2), on(2))
        assertEquals(listOf(p1, p2), on(3))
        assertEquals(listOf(p1, p2), on(4))
        assertEquals(listOf(e1), on(7))
        assertEquals(3, on(null).size)
        // A shelf deleted meanwhile filters nothing.
        assertEquals(3, on(99).size)
    }

    @Test
    fun aLongShelfNameIsCutBetweenCharacters() {
        assertEquals("abc", LibraryLogic.limit("abc", 3))
        assertEquals("ab", LibraryLogic.limit("abc", 2))
        // The matra stays with its letter, the emoji stays whole.
        assertEquals("ক", LibraryLogic.limit("ককি", 2))
        // So does a conjunct: ka, virama, ssa.
        assertEquals("ক", LibraryLogic.limit("কক্ষ", 3))
        assertEquals("a", LibraryLogic.limit("a\uD83D\uDE00", 2))
    }

    @Test
    fun cardLabels() {
        val words = LibraryLogic.LabelWords(new = "New", finished = "Finished")
        assertEquals("New", LibraryLogic.label(book("a"), words, "en"))
        assertEquals("Finished", LibraryLogic.label(book("a", status = BookStatus.FINISHED), words, "en"))
        assertEquals("48%", LibraryLogic.label(book("a", status = BookStatus.READING, progress = 0.48), words, "en"))
        assertEquals("PDF · 48%", LibraryLogic.label(book("a", format = "pdf", status = BookStatus.READING, progress = 0.48), words, "en"))
        assertEquals("TXT · New", LibraryLogic.label(book("a", format = "txt"), words, "en"))
        // Opened, still on its first page; then the first pages of a long book.
        assertEquals("PDF · New", LibraryLogic.label(book("a", format = "pdf", status = BookStatus.READING), words, "en"))
        assertEquals("1%", LibraryLogic.label(book("a", status = BookStatus.READING, progress = 0.002), words, "en"))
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
