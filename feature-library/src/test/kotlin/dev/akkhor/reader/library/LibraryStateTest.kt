package dev.akkhor.reader.library

import dev.akkhor.reader.data.db.AutoShelf
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookShelfEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStateTest {
    private fun book(id: Long, title: String, format: String = "epub", status: String = BookStatus.NEW) = BookEntity(
        id = id, path = "/b/$id", name = "$id.$format", folder = "b", format = format, size = 1, mtime = 1,
        title = title, authors = "Author ${id % 100}", status = status, addedAt = id,
    )

    private fun shelf(id: Long, auto: String? = null, position: Int = id.toInt()) = ShelfCount(id, "s$id", position, auto, enabled = true, count = 0)

    private fun input(books: List<BookEntity>) = LibraryInput(books, emptyList(), emptyList(), LibraryFilter(), SortOrder.TITLE, null)

    @Test
    fun partsWhoseInputStaysAreKept() {
        val maker = LibraryMaker()
        val start = input(listOf(book(1, "Banana"), book(2, "Apple")))
        val first = maker.make(start)
        assertEquals(listOf(2L, 1L), first.shown.map { it.id })
        // Typing does not sort the library again.
        val typed = maker.make(start.copy(query = "ban"))
        assertSame(first.shown, typed.shown)
        assertEquals(listOf(1L), typed.found.map { it.id })
        assertEquals(1, maker.sorts)
        // A new shelf folds nothing.
        maker.make(start.copy(shelves = listOf(shelf(1))))
        assertEquals(2, maker.folded)
        assertEquals(1, maker.sorts)
    }

    @Test
    fun automaticShelvesAreCountedAndComeFirst() {
        val books = listOf(book(1, "a", "pdf", BookStatus.READING), book(2, "b", "pdf"), book(3, "c", status = BookStatus.FINISHED))
        val shelves = listOf(shelf(10, position = 0), shelf(11, AutoShelf.UNFINISHED, 1), shelf(12, AutoShelf.format("pdf"), 2))
        // Book 99 left the library (missing or removed); its row on the shelf stays.
        val links = listOf(BookShelfEntity(1, 10), BookShelfEntity(3, 10), BookShelfEntity(99, 10))
        val view = LibraryMaker().make(input(books).copy(shelves = shelves, links = links))
        assertEquals(listOf(11L to 1, 12L to 2, 10L to 2), view.shelves.map { it.id to it.count })
        assertEquals(setOf("pdf", "epub"), view.formats)
        assertEquals(listOf(1L, 3L), view.fans[10L]?.map { it.id })
    }

    @Test
    fun theStateFollowsBooksFiltersAndTyping() = runBlocking {
        val books = MutableStateFlow(listOf(book(1, "Gora"), book(2, "Emma", "pdf")))
        val settings = MutableStateFlow(AppSettings(sort = SortOrder.TITLE))
        val state = LibraryState(books, MutableStateFlow(emptyList()), MutableStateFlow(emptyList()), settings, Dispatchers.Default, searchPause = 40)
        val made = ArrayList<LibraryView>()
        val view = state.view.onEach { made += it }.stateIn(this)
        withTimeout(5000) {
            assertNull(view.value.query)
            assertEquals(listOf(2L, 1L), view.value.shown.map { it.id })
            settings.value = settings.value.copy(filter = LibraryFilter(formats = setOf("pdf")))
            view.first { v -> v.shown.map { it.id } == listOf(2L) }
            // Three quick keys are one search.
            state.search("g")
            state.search("go")
            state.search("gor")
            val found = view.first { it.query != null }
            assertEquals("gor", found.query)
            assertEquals(listOf(1L), found.found.map { it.id })
            // Search looks through the whole library, not the filtered part.
            assertEquals(listOf(2L), found.shown.map { it.id })
            books.value = books.value + book(3, "Gorky")
            view.first { it.found.size == 2 }
            state.search(null)
            view.first { it.query == null }
        }
        assertTrue(made.none { it.query == "g" || it.query == "go" })
        coroutineContext.cancelChildren()
    }

    @Test
    fun tenThousandBooks() {
        val words = listOf("গোরা", "गोदान", "Middlemarch", "চোখের বালি", "Émile", "निर्मला", "The Odyssey", "Lecture")
        val books = (1L..10_000L).map { book(it, "${words[(it % words.size).toInt()]} ${it * 7919 % 10_000}", if (it % 3 == 0L) "pdf" else "epub") }
        val maker = LibraryMaker()
        val shelves = listOf(shelf(1), shelf(2, AutoShelf.format("pdf")))
        val links = (1L..10_000L step 2).map { BookShelfEntity(it, 1) }
        val start = input(books).copy(shelves = shelves, links = links)
        val t0 = System.nanoTime()
        val view = maker.make(start)
        val t1 = System.nanoTime()
        assertEquals(10_000, view.shown.size)
        assertEquals(10_000, maker.folded)
        assertEquals(listOf(2L to 3333, 1L to 5000), view.shelves.map { it.id to it.count })
        // One scan batch: fifty books changed place in Room, one got a new title.
        val next = books.mapIndexed { i, b -> if (i < 50) b.copy(progress = 0.5) else if (i == 60) b.copy(title = "New name") else b }
        maker.make(start.copy(books = next))
        assertEquals(10_001, maker.folded)
        val t2 = System.nanoTime()
        val found = maker.make(start.copy(books = next, query = "গোরা"))
        val t3 = System.nanoTime()
        assertEquals(1250, found.found.size)
        assertEquals(2, maker.sorts)
        val filtered = maker.make(start.copy(books = next, filter = LibraryFilter(shelfId = 1, formats = setOf("pdf"))))
        assertEquals(1667, filtered.shown.size)
        println("10,000 books: first ${(t1 - t0) / 1_000_000} ms, one batch ${(t2 - t1) / 1_000_000} ms, one search ${(t3 - t2) / 1_000_000} ms")
        // Not a measurement, only a guard against folding per comparison again.
        assertTrue("too slow: ${(t3 - t0) / 1_000_000} ms", t3 - t0 < 10_000_000_000L)
    }
}
