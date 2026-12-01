package dev.akkhor.reader.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** DAOs on an in-memory database (Robolectric): books, shelves with their cascade, the Undo paths, recent searches. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DaoTest {
    private lateinit var db: AkkhorDatabase

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AkkhorDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun close() = db.close()

    private fun book(path: String, title: String? = null, fp: String? = null) = BookEntity(
        path = path,
        name = path.substringAfterLast('/'),
        folder = "Download",
        format = "pdf",
        size = 100,
        mtime = 1,
        fingerprint = fp,
        title = title,
        addedAt = 10,
    )

    @Test
    fun pathsAreUniqueAndBatchesWrite() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf"), book("/b.pdf"), book("/a.pdf")), emptyList())
        assertEquals(2, books.count())
        val a = books.byPath("/a.pdf")!!
        books.writeBatch(emptyList(), listOf(a.copy(title = "A")))
        assertEquals("A", books.get(a.id)!!.title)
        assertEquals(2, books.observeLibrary().first().size)
    }

    @Test
    fun missingAndRemovedBooksLeaveTheLibrary() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf", fp = "f1"), book("/b.pdf")), emptyList())
        val a = books.byPath("/a.pdf")!!
        val b = books.byPath("/b.pdf")!!
        books.markMissing(listOf(a.id))
        assertEquals(listOf(b.id), books.observeLibrary().first().map { it.id })
        assertNotNull(books.missingTwin("f1", 100))
        assertNull(books.missingTwin("f1", 101))
        books.setRemoved(listOf(b.id), true)
        assertEquals(0, books.count())
        books.setRemoved(listOf(b.id), false)
        assertEquals(1, books.count())
    }

    @Test
    fun statusAndItsUndo() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf")), emptyList())
        val a = books.byPath("/a.pdf")!!.copy(progress = 0.5, status = BookStatus.READING)
        books.update(listOf(a))
        val before = books.getAll(listOf(a.id))
        books.setStatus(listOf(a.id), BookStatus.NEW, null)
        assertEquals(0.0, books.get(a.id)!!.progress, 0.0)
        books.restore(before)
        assertEquals(0.5, books.get(a.id)!!.progress, 0.0)
        assertEquals(BookStatus.READING, books.get(a.id)!!.status)
        books.setStatus(listOf(a.id), BookStatus.FINISHED, 99)
        assertEquals(99L, books.get(a.id)!!.finishedAt)
        assertEquals(0.5, books.get(a.id)!!.progress, 0.0)
    }

    @Test
    fun coversAreAskedForOnce() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf"), book("/b.pdf")), emptyList())
        val a = books.byPath("/a.pdf")!!
        books.setCover(a.id, "f.webp", 0xFF000000.toInt())
        assertEquals(listOf("/b.pdf"), books.needingCovers().map { it.path })
    }

    @Test
    fun shelvesCascadeAndUndo() = runTest {
        val books = db.books()
        val shelves = db.shelves()
        books.writeBatch(listOf(book("/a.pdf"), book("/b.pdf")), emptyList())
        val ids = books.observeLibrary().first().map { it.id }
        val s1 = shelves.create("Bangla")
        val s2 = shelves.create("Poetry")
        // L11: add to both, in one transaction, then Undo.
        val before = shelves.applyShelves(ids, add = listOf(s1, s2), remove = emptyList())
        assertTrue(before.isEmpty())
        assertEquals(listOf(2, 2), shelves.observeShelves().first().map { it.count })
        shelves.restoreMembership(ids, before)
        assertEquals(listOf(0, 0), shelves.observeShelves().first().map { it.count })
        shelves.applyShelves(ids, add = listOf(s1), remove = emptyList())
        // Deleting a shelf keeps the books; Undo brings the shelf and its books back.
        val shelf = shelves.all().first { it.id == s1 }
        val rows = shelves.rowsOf(s1)
        shelves.delete(s1)
        assertEquals(2, books.count())
        assertTrue(shelves.membership(ids).isEmpty())
        shelves.restoreShelf(shelf, rows)
        assertEquals(2, shelves.observeShelves().first().first { it.id == s1 }.count)
        // Deleting a book drops its shelf rows.
        books.delete(listOf(ids[0]))
        assertEquals(1, shelves.rowsOf(s1).size)
        // Reorder.
        shelves.reorder(listOf(s2, s1))
        assertEquals(listOf(s2, s1), shelves.all().map { it.id })
    }

    @Test
    fun recentSearchesKeepTheLastTen() = runTest {
        val dao = db.recentSearches()
        repeat(12) { dao.add("q$it", it.toLong()) }
        dao.add("q3", 100)
        val list = dao.observe().first().map { it.text }
        assertEquals(10, list.size)
        assertEquals("q3", list.first())
        assertFalse("q0" in list)
    }

    @Test
    fun theSchemaIsExported() {
        // Room writes it at build time (ksp room.schemaLocation); CI commits it.
        val schema = File("schemas/dev.akkhor.reader.data.db.AkkhorDatabase/1.json")
        assertTrue("schema not found at ${schema.absolutePath}", schema.isFile)
        val text = schema.readText()
        for (table in listOf("book", "shelf", "book_shelf", "folder", "recent_search")) {
            assertTrue("table $table", text.contains("\"tableName\": \"$table\""))
        }
    }
}
