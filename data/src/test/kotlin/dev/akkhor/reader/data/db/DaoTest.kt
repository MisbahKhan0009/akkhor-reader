package dev.akkhor.reader.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.akkhor.reader.data.passwords.PasswordStore
import dev.akkhor.reader.data.passwords.SealedPassword
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun fileOf(b: BookEntity) = BookFileUpdate(
        b.id, b.path, b.treeUri, b.name, b.folder, b.format, b.size, b.mtime, b.fingerprint, b.supported,
        b.isProtected, b.passwordNeeded, b.title, b.authors, b.language, b.hasCover,
    )

    private suspend fun add(path: String, fp: String? = null): BookEntity {
        db.books().insert(listOf(book(path, fp = fp)))
        return db.books().byPath(path)!!
    }

    @Test
    fun theScannerNeverTouchesTheUsersColumns() = runTest {
        val books = db.books()
        val a = add("/a.pdf", "f1")
        val before = fileOf(a).copy(path = "/moved/a.pdf", size = 7)
        // Read, finished and removed after the scanner looked at the row.
        books.markOpened(a.id, 50)
        books.savePosition(a.id, "loc", 0.5)
        books.setAppearance(a.id, "{}")
        books.setScreenCounts(a.id, "k", "[1]")
        books.setStatus(listOf(a.id), BookStatus.FINISHED, 60)
        books.setRemoved(listOf(a.id), true)
        books.setCover(a.id, "f1", "f1.webp", 1)
        books.writeBatch(emptyList(), listOf(before))
        val b = books.get(a.id)!!
        assertEquals("/moved/a.pdf", b.path)
        assertEquals(7L, b.size)
        assertEquals("loc", b.locator)
        assertEquals(0.5, b.progress, 0.0)
        assertEquals(BookStatus.FINISHED, b.status)
        assertEquals("f1.webp", b.coverFile)
        assertEquals("[1]", b.screenCounts)
        assertTrue(b.removed)
        // New content: the cover and counts go, the place stays.
        books.writeBatch(emptyList(), listOf(before.copy(fingerprint = "f2")), listOf(a.id))
        val c = books.get(a.id)!!
        assertNull(c.coverFile)
        assertNull(c.screenCounts)
        assertEquals("loc", c.locator)
        assertEquals("{}", c.appearance)
    }

    @Test
    fun aPathTakenMeanwhileDoesNotStopTheScan() = runTest {
        val a = add("/a.pdf")
        val b = add("/b.pdf")
        db.books().writeBatch(emptyList(), listOf(fileOf(a).copy(path = "/b.pdf"), fileOf(b).copy(title = "B")))
        assertEquals("/a.pdf", db.books().get(a.id)!!.path)
        assertEquals("B", db.books().get(b.id)!!.title)
    }

    @Test
    fun longListsAreCutIntoParts() = runTest {
        val books = db.books()
        val shelves = db.shelves()
        books.insert(List(2_000) { book("/$it.pdf") })
        val ids = books.scanRows().map { it.id }
        assertEquals(2_000, ids.size)
        books.setMissing(ids, true)
        assertEquals(0, books.count())
        books.setMissing(ids, false)
        books.setStatus(ids, BookStatus.FINISHED, 1)
        books.setRemoved(ids, true)
        assertEquals(2_000, books.getAll(ids).count { it.removed && it.status == BookStatus.FINISHED })
        val s = shelves.create("All of them")
        val before = shelves.applyShelves(ids, listOf(s), emptyList())
        assertEquals(2_000, shelves.membership(ids).size)
        shelves.restoreMembership(ids, before)
        assertEquals(0, shelves.membership(ids).size)
        books.delete(ids)
        assertEquals(0, books.scanRows().size)
    }

    @Test
    fun theReaderKeepsThePlace() = runTest {
        val books = db.books()
        val a = add("/a.pdf")
        books.markOpened(a.id, 50)
        assertEquals(BookStatus.READING, books.get(a.id)!!.status)
        assertEquals(50L, books.get(a.id)!!.openedAt)
        books.setStatus(listOf(a.id), BookStatus.FINISHED, 60)
        books.markOpened(a.id, 70)
        books.savePosition(a.id, "x", 0.1)
        assertEquals("a finished book stays finished", BookStatus.FINISHED, books.get(a.id)!!.status)
        assertEquals("x", books.get(a.id)!!.locator)
    }

    @Test
    fun automaticShelvesAreMadeOnce() = runTest {
        val shelves = db.shelves()
        shelves.ensureAuto(mapOf(AutoShelf.RECENT to "Recent", AutoShelf.FINISHED to "Finished"))
        shelves.ensureAuto(mapOf(AutoShelf.RECENT to "Recent", AutoShelf.format("pdf") to "PDF"))
        val all = shelves.all()
        assertEquals(listOf(AutoShelf.RECENT, AutoShelf.FINISHED, "format:pdf"), all.map { it.auto })
        shelves.setEnabled(all[0].id, false)
        assertFalse(shelves.all()[0].enabled)
    }

    @Test
    fun passwordsAreKeptByContent() = runTest {
        val store = PasswordStore(ApplicationProvider.getApplicationContext())
        store.put("f1", SealedPassword(byteArrayOf(1), byteArrayOf(2, 3)))
        store.put("f1", SealedPassword(byteArrayOf(4), byteArrayOf(5)))
        assertEquals(4.toByte(), store.get("f1")!!.iv[0])
        assertEquals(5.toByte(), store.get("f1")!!.data[0])
        store.delete("f1")
        assertNull(store.get("f1"))
    }

    @Test
    fun booksTradePathsInOneStep() = runTest {
        val books = db.books()
        val a = add("/a.pdf", "fa")
        val b = add("/b.pdf", "fb")
        books.writeMoves(
            listOf(a.id, b.id),
            listOf(book("/b.pdf", fp = "fc")),
            listOf(fileOf(a).copy(path = "/c.pdf"), fileOf(b).copy(path = "/a.pdf")),
            emptyList(),
        )
        assertEquals("/c.pdf", books.get(a.id)!!.path)
        assertEquals("/a.pdf", books.get(b.id)!!.path)
        assertEquals("fc", books.byPath("/b.pdf")!!.fingerprint)
        assertEquals(3, books.count())
    }

    @Test
    fun anUnreadCopyGivesItsFileOnlyWhileItIsUnread() = runTest {
        val books = db.books()
        val read = add("/a.pdf", "f")
        val copy = add("/copy.pdf", "f")
        val s = db.shelves().create("S")
        db.shelves().link(listOf(BookShelfEntity(copy.id, s)))
        books.markOpened(read.id, 5)
        books.savePosition(read.id, "here", 0.6)
        books.setMissing(listOf(read.id), true)
        assertFalse("other content by now", books.adopt(read.id, copy.id, "g"))
        assertTrue(books.scanRows().single { it.id == copy.id }.shelved)
        assertFalse(books.scanRows().single { it.id == read.id }.shelved)
        assertTrue(books.adopt(read.id, copy.id, "f"))
        val now = books.get(read.id)!!
        assertEquals("/copy.pdf", now.path)
        assertEquals("here", now.locator)
        assertFalse(now.missing)
        assertNull(books.get(copy.id))
        assertEquals(listOf(read.id), db.shelves().rowsOf(s).map { it.bookId })
        val opened = add("/copy2.pdf", "f")
        books.markOpened(opened.id, 6)
        assertFalse("it is being read", books.adopt(read.id, opened.id, "f"))
        assertEquals("/copy2.pdf", books.get(opened.id)!!.path)
    }

    @Test
    fun everyOlderVersionOpensWithItsBooks() = runTest {
        for (version in 1..3) olderVersionOpens(version)
    }

    private suspend fun olderVersionOpens(version: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-test.db"
        context.deleteDatabase(name)
        // The old version from its committed schema.
        val v1 = JSONObject(File("schemas/dev.akkhor.reader.data.db.AkkhorDatabase/$version.json").readText()).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = v1.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                val table = e.getString("tableName")
                old.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = e.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = v1.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL(
                "INSERT INTO book (path, name, folder, format, size, mtime, supported, protected, password_needed, has_cover, progress, status, added_at, missing, removed) " +
                    "VALUES ('/a.pdf', 'a.pdf', 'D', 'pdf', 1, 1, 1, 0, 0, 0, 0.25, 'reading', 1, 0, 0)",
            )
            old.version = version
        }
        val now = Room.databaseBuilder(context, AkkhorDatabase::class.java, name)
            .addMigrations(AkkhorDatabase.MIGRATION_1_2, AkkhorDatabase.MIGRATION_2_3, AkkhorDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        val a = now.books().byPath("/a.pdf")!!
        assertEquals(0.25, a.progress, 0.0)
        assertNull(a.appearance)
        assertNull(a.page)
        now.close()
        context.deleteDatabase(name)
    }

    @Test
    fun thePageGoesWithThePlace() = runTest {
        val books = db.books()
        val a = add("/a.pdf", "f1")
        books.savePosition(a.id, "loc", 0.5, 7, 12)
        val read = books.get(a.id)!!
        assertEquals(7 to 12, read.page to read.pageTotal)
        // Unread starts over; its Undo brings the page back.
        books.setStatus(listOf(a.id), BookStatus.NEW, null)
        assertNull(books.get(a.id)!!.page)
        books.restoreStatus(listOf(read))
        assertEquals(7 to 12, books.get(a.id)!!.let { it.page to it.pageTotal })
        // A place whose page is not counted has none, not the last one.
        books.savePosition(a.id, "other", 0.6)
        assertNull(books.get(a.id)!!.page)
        books.setPage(a.id, 8, 12)
        assertEquals(8, books.get(a.id)!!.page)
        // Other content: other pages.
        books.clearDerived(a.id)
        assertNull(books.get(a.id)!!.pageTotal)
    }

    @Test
    fun pathsAreUniqueAndBatchesWrite() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf"), book("/b.pdf"), book("/a.pdf")), emptyList())
        assertEquals(2, books.count())
        val a = books.byPath("/a.pdf")!!
        books.writeBatch(emptyList(), listOf(fileOf(a).copy(title = "A")))
        assertEquals("A", books.get(a.id)!!.title)
        assertEquals(2, books.observeLibrary().first().size)
    }

    @Test
    fun missingAndRemovedBooksLeaveTheLibrary() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf", fp = "f1"), book("/b.pdf")), emptyList())
        val a = books.byPath("/a.pdf")!!
        val b = books.byPath("/b.pdf")!!
        books.setMissing(listOf(a.id), true)
        assertEquals(listOf(b.id), books.observeLibrary().first().map { it.id })
        books.setRemoved(listOf(a.id), true)
        books.bringBack(a.id)
        assertEquals(2, books.count())
        books.setMissing(listOf(a.id), true)
        books.setRemoved(listOf(b.id), true)
        assertEquals(0, books.count())
        books.setRemoved(listOf(b.id), false)
        assertEquals(1, books.count())
    }

    @Test
    fun statusAndItsUndo() = runTest {
        val books = db.books()
        books.writeBatch(listOf(book("/a.pdf")), emptyList())
        val a = books.byPath("/a.pdf")!!
        books.savePosition(a.id, "p", 0.5)
        val before = books.getAll(listOf(a.id))
        books.setStatus(listOf(a.id), BookStatus.NEW, null)
        assertEquals(0.0, books.get(a.id)!!.progress, 0.0)
        assertNull("unread starts from the beginning", books.get(a.id)!!.locator)
        // A cover made while the Undo shows is not lost with it.
        books.setCover(a.id, null, "c.webp", null)
        books.restoreStatus(before)
        assertEquals("c.webp", books.get(a.id)!!.coverFile)
        assertEquals("p", books.get(a.id)!!.locator)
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
        books.setCover(a.id, "older content", "old.webp", 1)
        assertNull("a cover of other content is not stored", books.get(a.id)!!.coverFile)
        books.setCover(a.id, null, "f.webp", 0xFF000000.toInt())
        assertEquals(listOf(books.byPath("/b.pdf")!!.id), books.needingCovers())
        assertEquals(1, books.coverUsers("f.webp"))
        assertEquals(listOf("f.webp"), books.coverFiles())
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
        val schema = File("schemas/dev.akkhor.reader.data.db.AkkhorDatabase/3.json")
        assertTrue("schema not found at ${schema.absolutePath}", schema.isFile)
        val text = schema.readText()
        for (table in listOf("book", "shelf", "book_shelf", "folder", "recent_search")) {
            assertTrue("table $table", text.contains("\"tableName\": \"$table\""))
        }
    }
}
