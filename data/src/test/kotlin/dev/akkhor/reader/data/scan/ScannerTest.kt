package dev.akkhor.reader.data.scan

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookFileUpdate
import dev.akkhor.reader.data.db.FolderEntity
import dev.akkhor.reader.data.db.ScanRow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Scanner rules over a temporary folder tree: skips, formats, unchanged
 * files, relink of moved files, missing books, batches. The engine does
 * not load on the JVM, so a fake inspector stands in for peek and
 * fingerprint (the real ones are checked on the emulator).
 */
class ScannerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    /** An in-memory store with Room's rules: unique path, ids from 1. */
    private class MemoryStore : ScanStore {
        val books = LinkedHashMap<Long, BookEntity>()
        var folders: List<FolderEntity> = emptyList()
        var writes = 0
        private var nextId = 1L

        override suspend fun rows() =
            books.values.map { ScanRow(it.id, it.path, it.treeUri, it.name, it.size, it.mtime, it.fingerprint, it.openedAt, it.status, shelves.any { s -> s.first == it.id }, it.missing, it.removed) }
        override suspend fun get(id: Long) = books[id]
        override suspend fun byPath(path: String) = books.values.firstOrNull { it.path == path }?.id
        override suspend fun write(inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>) {
            writes++
            for (b in inserts) {
                if (books.values.any { it.path == b.path }) continue
                val id = nextId++
                books[id] = b.copy(id = id)
            }
            // Like Room's partial update: the user's columns are not touched.
            for (u in updates) {
                books[u.id] = books[u.id]!!.copy(
                    path = u.path, treeUri = u.treeUri, name = u.name, folder = u.folder, format = u.format, size = u.size,
                    mtime = u.mtime, fingerprint = u.fingerprint, supported = u.supported, isProtected = u.isProtected,
                    passwordNeeded = u.passwordNeeded, title = u.title, authors = u.authors, language = u.language,
                    hasCover = u.hasCover, missing = u.missing,
                )
            }
            for (id in contentChanged) books[id] = books[id]!!.copy(coverFile = null, coverTint = null, pages = null, lengthChars = null)
        }
        val shelves = HashSet<Pair<Long, Long>>()
        override suspend fun adopt(reader: Long, copy: Long, fingerprint: String): Boolean {
            val c = books[copy]!!
            if (c.openedAt != null || c.status != "new" || c.missing || c.fingerprint != fingerprint) return false
            books[copy] = c.copy(path = "moved:$copy", missing = true)
            books[reader] = books[reader]!!.copy(path = c.path, name = c.name, treeUri = c.treeUri, size = c.size, mtime = c.mtime, missing = false)
            shelves += shelves.filter { it.first == copy }.map { reader to it.second }
            shelves.removeAll { it.first == copy }
            books.remove(copy)
            checkPaths()
            return true
        }
        /** Paths are unique, as in SQLite, `moved:` names too. */
        private fun checkPaths() = check(books.values.map { it.path }.toSet().size == books.size) { "UNIQUE constraint failed: book.path" }
        override suspend fun writeMoves(leaving: Collection<Long>, inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>) {
            for (id in leaving) books[id] = books[id]!!.copy(path = "moved:$id", missing = true)
            checkPaths()
            for (u in updates) check(books.values.none { it.path == u.path && it.id != u.id } || updates.any { it.id != u.id && books[it.id]!!.path == u.path }) { "path taken: ${u.path}" }
            write(emptyList(), updates, contentChanged)
            for (i in inserts) check(books.values.none { it.path == i.path }) { "path taken: ${i.path}" }
            write(inserts, emptyList(), emptyList())
            checkPaths()
        }
        override suspend fun setMissing(ids: List<Long>, missing: Boolean) {
            ids.forEach { id -> books[id]?.let { books[id] = it.copy(missing = missing) } }
        }
        override suspend fun bringBack(id: Long) {
            books[id] = books[id]!!.copy(missing = false, removed = false)
        }
        override suspend fun saveFolders(folders: List<FolderEntity>, all: Boolean) {
            this.folders = folders
            allFolders = all
        }
        var allFolders = true
        fun read(id: Long, progress: Double) {
            books[id] = books[id]!!.copy(progress = progress, status = "reading", locator = "at $progress", openedAt = 5)
        }
        fun byName(name: String) = books.values.single { it.name == name }
    }

    /** Documents behind content URIs: URI to content. */
    private val documents = HashMap<String, String>()

    private val presence = Presence { path -> if (path.startsWith("content:")) path in documents else File(path).exists() }

    private fun document(uri: String, name: String, content: String, tree: String? = null, dated: Boolean = true): FoundFile {
        documents[uri] = content
        val size = if (dated) content.length.toLong() else 0L
        return FoundFile(uri, name, "Files", tree ?: "files", ScanRules.formatOf(name)!!, size, if (dated) 7L else 0L, tree)
    }

    /** Fingerprint is the content's hash; a file named *.drm.epub is protected. */
    private val inspector = Inspector { f ->
        val bytes = documents[f.path]?.toByteArray() ?: File(f.path).readBytes()
        Inspection(
            fingerprint = "%016x".format(bytes.contentHashCode().toLong() and 0xFFFFFFFFL),
            formatId = when (f.extFormat) {
                "kfx" -> "kfx"
                "azw3", "azw" -> "mobi"
                "fb2.zip" -> "fb2"
                else -> f.extFormat
            },
            supported = f.extFormat !in ScanRules.NAMED_ONLY,
            isProtected = f.name.endsWith(".drm.epub"),
            needsPassword = false,
            title = "Title of " + f.name.substringBefore('.'),
            authors = listOf("A"),
            language = "bn",
            hasCover = true,
        )
    }

    private fun put(path: String, content: String = path): File {
        val f = File(tmp.root, path)
        f.parentFile!!.mkdirs()
        f.writeText(content)
        return f
    }

    private fun tree() {
        put("Download/one.pdf")
        put("Download/two.EPUB")
        put("Books/Bangla/three.fb2.zip")
        put("Books/Bangla/four.azw3")
        put("Books/kindle.kfx")
        put("Books/notes.docx")
        put("Books/picture.jpg")
        put("Android/data/com.app/hidden.pdf")
        put("Android/obb/game.epub")
        put("Android/media/kept.txt")
        put(".hidden/secret.pdf")
        put("Music/.nomedia", "")
        put("Music/album.pdf")
        put("Comics/a.cbz")
        put("Comics/b.cbr")
    }

    @Test
    fun walkKeepsBooksAndSkipsTheRightFolders() {
        tree()
        val names = ScanRules.walk(tmp.root).map { it.name }.toSet()
        assertEquals(
            setOf("one.pdf", "two.EPUB", "three.fb2.zip", "four.azw3", "kindle.kfx", "kept.txt", "a.cbz", "b.cbr"),
            names,
        )
    }

    @Test
    fun formatsByExtension() {
        assertEquals("pdf", ScanRules.formatOf("A.PDF"))
        assertEquals("fb2.zip", ScanRules.formatOf("x.fb2.zip"))
        assertNull(ScanRules.formatOf("x.zip"))
        assertNull(ScanRules.formatOf(".pdf"))
        assertNull(ScanRules.formatOf("README"))
        assertNull(ScanRules.formatOf("a.pdf", setOf("epub")))
        assertEquals("fb2", ScanRules.storedFormat("fb2.zip", null))
        assertEquals("mobi", ScanRules.storedFormat("azw3", null))
        assertEquals("epub", ScanRules.storedFormat("pdf", "epub"))
    }

    @Test
    fun firstScanAddsEveryBookWithWhatPeekSaid() = runTest {
        tree()
        val store = MemoryStore()
        val progress = mutableListOf<ScanProgress>()
        val r = Scanner(store, inspector, now = { 1000L }).scan(ScanRules.walk(tmp.root)) { progress += it }
        assertEquals(8, r.books)
        assertEquals(8, r.added)
        assertEquals(8, store.books.size)
        val kfx = store.byName("kindle.kfx")
        assertFalse("kfx is named, not read", kfx.supported)
        val cbr = store.byName("b.cbr")
        assertFalse(cbr.supported)
        val three = store.byName("three.fb2.zip")
        assertEquals("fb2", three.format)
        assertEquals("Title of three", three.displayTitle)
        assertEquals("Bangla".let { "Books/$it" }, three.folder)
        assertEquals(1000L, three.addedAt)
        // Counts only grow, and the last one says done.
        assertTrue(progress.zipWithNext().all { (a, b) -> b.books >= a.books && b.folders >= a.folders })
        assertTrue(progress.last().done)
        assertEquals(r.folders, store.folders.size)
        assertEquals(store.folders.sumOf { it.bookCount }, 8)
    }

    @Test
    fun unchangedFilesAreNotLookedAtAgain() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        var looked = 0
        val counting = Inspector { looked++; inspector.inspect(it) }
        val r = Scanner(store, counting).scan(ScanRules.walk(tmp.root))
        assertEquals(0, looked)
        assertEquals(8, r.unchanged)
        assertEquals(0, r.added)
    }

    @Test
    fun aChangedFileIsReadAgainAndKeepsItsReadingState() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val one = store.byName("one.pdf")
        store.books[one.id] = one.copy(progress = 0.4, status = "reading", coverFile = "x.webp")
        val f = File(tmp.root, "Download/one.pdf")
        f.writeText("a new edition, longer")
        f.setLastModified(f.lastModified() + 5000)
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(1, r.updated)
        val after = store.byName("one.pdf")
        assertEquals(0.4, after.progress, 0.0)
        assertEquals("reading", after.status)
        assertNull("new content, new cover", after.coverFile)
        assertEquals(f.length(), after.size)
    }

    @Test
    fun aMovedFileKeepsItsRow() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val two = store.byName("two.EPUB")
        store.books[two.id] = two.copy(progress = 0.7)
        // Moved away: missing after a full scan.
        val moved = File(tmp.root, "Download/two.EPUB")
        val content = moved.readText()
        moved.delete()
        val r1 = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(1, r1.missing)
        assertTrue(store.books[two.id]!!.missing)
        // Back in another folder: the same row, relinked.
        put("Books/moved/two.epub", content)
        val r2 = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(1, r2.relinked)
        assertEquals(0, r2.added)
        val back = store.books[two.id]!!
        assertFalse(back.missing)
        assertEquals(0.7, back.progress, 0.0)
        assertTrue(back.path.endsWith("Books/moved/two.epub"))
        assertEquals(8, store.books.size)
    }

    @Test
    fun booksNotSeenAreMarkedMissingNeverDeleted() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        File(tmp.root, "Comics").deleteRecursively()
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(2, r.missing)
        assertEquals(8, store.books.size)
        assertEquals(2, store.books.values.count { it.missing })
        assertTrue(store.allFolders)
    }

    @Test
    fun aFileMovedBetweenTwoScansKeepsItsRow() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val one = store.byName("one.pdf")
        store.read(one.id, 0.6)
        File(tmp.root, "Books/PDF").mkdirs()
        assertTrue(File(tmp.root, "Download/one.pdf").renameTo(File(tmp.root, "Books/PDF/one, renamed.pdf")))
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(1, r.relinked)
        assertEquals(0, r.added)
        assertEquals(0, r.missing)
        assertEquals(8, store.books.size)
        val after = store.books[one.id]!!
        assertTrue(after.path.endsWith("Books/PDF/one, renamed.pdf"))
        assertEquals("one, renamed.pdf", after.name)
        assertEquals(0.6, after.progress, 0.0)
        assertEquals("at 0.6", after.locator)
        assertFalse(after.missing)
    }

    private fun untitled() = Inspector { inspector.inspect(it).copy(title = null, authors = emptyList()) }

    @Test
    fun aNewFileUnderAMovedBooksOldNameIsAnotherBook() = runTest {
        for (folder in listOf("Aaa", "Zzz")) { // walked before and after the old place
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val f = put("Download/book.pdf", "the first")
            val store = MemoryStore()
            Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            val id = store.byName("book.pdf").id
            store.read(id, 0.6)
            File(tmp.root, folder).mkdirs()
            assertTrue(f.renameTo(File(tmp.root, "$folder/book.pdf")))
            put("Download/book.pdf", "quite another book")
            Scanner(store, untitled()).scan(ScanRules.walk(tmp.root))
            assertEquals(2, store.books.size)
            assertTrue(store.books[id]!!.path.endsWith("$folder/book.pdf"))
            assertEquals(0.6, store.books[id]!!.progress, 0.0)
            val other = store.books.values.single { it.id != id }
            assertTrue(other.path.endsWith("Download/book.pdf"))
            assertEquals(0.0, other.progress, 0.0)
            assertNull(other.title)
            assertTrue(store.books.values.none { it.missing })
            assertEquals(2, Scanner(store, inspector).scan(ScanRules.walk(tmp.root)).unchanged)
        }
    }

    @Test
    fun twoFilesThatTradeNamesKeepTheirPlaces() = runTest {
        val a = put("D/a.pdf", "content a")
        val b = put("D/b.pdf", "content of b")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val idA = store.byName("a.pdf").id
        val idB = store.byName("b.pdf").id
        store.read(idA, 0.1)
        store.read(idB, 0.9)
        val t = File(tmp.root, "t")
        a.renameTo(t); b.renameTo(a); t.renameTo(b)
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(2, r.relinked)
        assertEquals("b.pdf", store.books[idA]!!.name)
        assertEquals(0.1, store.books[idA]!!.progress, 0.0)
        assertEquals("a.pdf", store.books[idB]!!.name)
        assertEquals(0.9, store.books[idB]!!.progress, 0.0)
    }

    @Test
    fun aCopyTakesOverWhenTheReadFileIsDeleted() = runTest {
        val f = put("A/book.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val read = store.byName("book.pdf").id
        store.read(read, 0.6)
        put("B/copy.pdf", "same")
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val copy = store.byName("copy.pdf").id
        store.shelves += copy to 9L
        f.delete()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertFalse(store.books[read]!!.missing)
        assertTrue(store.books[read]!!.path.endsWith("B/copy.pdf"))
        assertEquals(0.6, store.books[read]!!.progress, 0.0)
        assertTrue((read to 9L) in store.shelves)
        assertFalse("the copy's empty row is gone", copy in store.books)
        val again = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(1, again.unchanged)
        assertEquals(0, again.relinked)
        // A copy that was read itself keeps its own row.
        put("A/book.pdf", "same")
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val second = store.byName("book.pdf").id
        store.read(second, 0.2)
        File(tmp.root, "A").deleteRecursively()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertTrue(store.books[second]!!.missing)
        assertEquals(0.2, store.books[second]!!.progress, 0.0)
        assertEquals(0.6, store.books[read]!!.progress, 0.0)
    }

    @Test
    fun aBookMovedOverAReadOneNeverBlocksLaterScans() = runTest {
        put("a.pdf", "aa")
        val b = put("b.pdf", "content b")
        put("c/a copy.pdf", "aa")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val read = store.byName("a.pdf").id
        val copy = store.byName("a copy.pdf").id
        store.read(read, 0.6)
        // b replaces a: the read book goes on in its copy.
        File(tmp.root, "a.pdf").delete()
        b.renameTo(File(tmp.root, "a.pdf"))
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertTrue(store.books[read]!!.path.endsWith("c/a copy.pdf"))
        assertFalse(copy in store.books)
        // It moves on, again and again.
        for (n in 1..3) {
            File(tmp.root, "d$n").mkdirs()
            assertTrue(File(store.books[read]!!.path).renameTo(File(tmp.root, "d$n/a.pdf")))
            Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            assertTrue(store.books[read]!!.path.endsWith("d$n/a.pdf"))
            assertEquals(0.6, store.books[read]!!.progress, 0.0)
            assertFalse(store.books[read]!!.missing)
        }
    }

    @Test
    fun anotherBookSavedOverAReadOneLeavesThePlaceWithItsCopy() = runTest {
        val f = put("Download/book.pdf", "the book")
        val store = MemoryStore()
        Scanner(store, titled).scan(ScanRules.walk(tmp.root))
        val read = store.byName("book.pdf").id
        store.read(read, 0.6)
        put("Books/copy.pdf", "the book")
        Scanner(store, titled).scan(ScanRules.walk(tmp.root))
        f.writeText("something else entirely")
        Scanner(store, titled).scan(ScanRules.walk(tmp.root))
        assertTrue(store.books[read]!!.path.endsWith("Books/copy.pdf"))
        assertEquals(0.6, store.books[read]!!.progress, 0.0)
        val other = store.books.values.single { it.path.endsWith("Download/book.pdf") }
        assertEquals(0.0, other.progress, 0.0)
        assertFalse(other.missing)
        assertEquals(2, Scanner(store, titled).scan(ScanRules.walk(tmp.root)).unchanged)
    }

    /** Titles from the content: its first two words. */
    private val titled = Inspector { f -> inspector.inspect(f).copy(title = File(f.path).readText().split(' ').take(2).joinToString(" ")) }

    @Test
    fun anEditedBookKeepsItsPlaceWhateverCopiesThereAre() = runTest {
        for (look in listOf(titled, untitled())) for (openedCopy in listOf(false, true)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val f = put("Download/book.pdf", "book one")
            val backup = put("Backup/book.pdf", "book one")
            val store = MemoryStore()
            Scanner(store, look).scan(ScanRules.walk(tmp.root))
            val id = store.books.values.single { it.path == f.path }.id
            val other = store.books.values.single { it.path == backup.path }.id
            store.read(id, 0.6)
            if (openedCopy) store.read(other, 0.1)
            f.writeText("book one with notes")
            Scanner(store, look).scan(ScanRules.walk(tmp.root))
            assertFalse("the place is on show", store.books[id]!!.missing)
            assertEquals(0.6, store.books[id]!!.progress, 0.0)
            if (look === titled) {
                assertEquals(f.path, store.books[id]!!.path)
                // The backup follows; then the notes are taken back again.
                backup.writeText("book one with notes")
                Scanner(store, look).scan(ScanRules.walk(tmp.root))
                f.writeText("book one")
                Scanner(store, look).scan(ScanRules.walk(tmp.root))
                assertEquals(f.path, store.books[id]!!.path)
                assertFalse(store.books[id]!!.missing)
            }
        }
    }

    @Test
    fun aCorrectedTitleKeepsThePlace() = runTest {
        val f = put("A/book.pdf", "wrong title inside")
        put("B/book.pdf", "wrong title inside")
        val store = MemoryStore()
        Scanner(store, titled).scan(ScanRules.walk(tmp.root))
        val id = store.books.values.single { it.path == f.path }.id
        store.read(id, 0.6)
        store.read(store.books.values.single { it.path != f.path }.id, 0.1)
        f.writeText("right name inside")
        Scanner(store, titled).scan(ScanRules.walk(tmp.root))
        assertEquals(f.path, store.books[id]!!.path)
        assertEquals(0.6, store.books[id]!!.progress, 0.0)
        assertFalse(store.books[id]!!.missing)
    }

    @Test
    fun aReadBookWinsOverOldRowsWithItsNewName() = runTest {
        // The other row was removed from the library, or its file is long gone.
        for (removed in listOf(true, false)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val first = put("book.pdf", "same")
            val store = MemoryStore()
            Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            val old = store.byName("book.pdf").id
            if (removed) {
                store.books[old] = store.books[old]!!.copy(removed = true)
            } else {
                store.books[old] = store.books[old]!!.copy(openedAt = 1, status = "reading", progress = 0.01)
                first.delete()
                Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            }
            val second = put("book (1).pdf", "same")
            if (!removed) store.books[old] = store.books[old]!!.copy(fingerprint = "changed for a moment")
            Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            if (!removed) store.books[old] = store.books[old]!!.copy(fingerprint = store.byName("book (1).pdf").fingerprint)
            val read = store.byName("book (1).pdf").id
            store.read(read, 0.6)
            first.delete()
            assertTrue(second.renameTo(first))
            Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
            val shown = store.books.values.single { !it.missing && !it.removed }
            assertEquals(read, shown.id)
            assertEquals(0.6, shown.progress, 0.0)
            assertEquals(first.path, shown.path)
        }
    }

    @Test
    fun theLastReadOfSeveralGoesOnInTheCopy() = runTest {
        put("a.pdf", "same")
        put("b.pdf", "same")
        put("c.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val a = store.byName("a.pdf").id
        val b = store.byName("b.pdf").id
        store.read(a, 0.01)
        store.books[a] = store.books[a]!!.copy(openedAt = 1)
        store.read(b, 0.6)
        File(tmp.root, "a.pdf").delete()
        File(tmp.root, "b.pdf").delete()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val shown = store.books.values.single { !it.missing }
        assertEquals(b, shown.id)
        assertEquals(0.6, shown.progress, 0.0)
    }

    @Test
    fun theOrderOfTheWalkDoesNotMatter() = runTest {
        for ((old, new) in listOf("Zed" to "Aaa", "Aaa" to "Zed")) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val f = put("$old/book.pdf", "book one")
            val copy = put("Mid/copy.pdf", "book one")
            val store = MemoryStore()
            Scanner(store, titled).scan(ScanRules.walk(tmp.root))
            val id = store.byName("book.pdf").id
            store.read(id, 0.6)
            File(tmp.root, new).mkdirs()
            copy.renameTo(File(tmp.root, "$new/copy.pdf"))
            f.writeText("quite another")
            Scanner(store, titled).scan(ScanRules.walk(tmp.root))
            assertTrue(store.books[id]!!.path.endsWith("$new/copy.pdf"))
            assertEquals(0.6, store.books[id]!!.progress, 0.0)
            assertEquals(0.0, store.books.values.single { it.path == f.path }.progress, 0.0)
        }
    }

    @Test
    fun aCopyOpenedDuringTheScanKeepsItsFile() = runTest {
        val f = put("a.pdf", "same")
        put("b/copy.pdf", "same")
        put("z.pdf", "last")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val read = store.byName("a.pdf").id
        val copy = store.byName("copy.pdf").id
        store.read(read, 0.6)
        f.delete()
        // Opened while the walk is on its way.
        val files = sequence {
            yieldAll(ScanRules.walk(tmp.root))
            store.read(copy, 0.1)
        }
        Scanner(store, inspector).scan(files)
        assertFalse(store.books[copy]!!.missing)
        assertTrue(store.books[copy]!!.path.endsWith("b/copy.pdf"))
        assertEquals(0.1, store.books[copy]!!.progress, 0.0)
        assertTrue(store.books[read]!!.missing)
    }

    @Test
    fun aCopyWithNewContentIsNotTheBookAnyMore() = runTest {
        val f = put("a.pdf", "same")
        val c = put("b/copy.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val read = store.byName("a.pdf").id
        store.read(read, 0.6)
        f.delete()
        c.writeText("now a different book")
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertTrue(store.books[read]!!.missing)
        assertEquals(0.0, store.byName("copy.pdf").progress, 0.0)
    }

    @Test
    fun aShelvedBookKeepsItsShelfThroughItsCopy() = runTest {
        val f = put("a.pdf", "same")
        put("b/copy.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val id = store.byName("a.pdf").id
        store.shelves += id to 4L
        f.delete()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertFalse(store.books[id]!!.missing)
        assertTrue(store.books[id]!!.path.endsWith("b/copy.pdf"))
    }

    @Test
    fun manyRandomMovesNeverMixUpPlaces() = runTest {
        // Every file's first words name its book. Whatever is moved, copied,
        // replaced, deleted or edited, a place never shows on other content
        // and is never lost while its book is still there.
        for (seed in 1..150) {
            val rnd = kotlin.random.Random(seed)
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val store = MemoryStore()
            val spots = listOf("a.pdf", "b.pdf", "x/a.pdf", "x/c.pdf", "y/b.pdf", "y/d.pdf")
            var next = 0
            // Each write has its own date, as on a phone: size and date are how a changed file is noticed.
            var clock = 1_700_000_000_000L
            fun dated(f: File) { clock += 1_000; f.setLastModified(clock) }
            fun title(path: String) = File(path).readText().split(' ').take(2).joinToString(" ")
            val placeOf = HashMap<Long, String>()
            val lastText = HashMap<Long, String>()
            spots.take(4).forEach { put(it, "book ${next++} ").let(::dated) }
            repeat(12) {
                Scanner(store, titled).scan(ScanRules.walk(tmp.root))
                val shown = store.books.values.filter { !it.missing && !it.removed }
                assertEquals("seed $seed", ScanRules.walk(tmp.root).map { it.path }.toSet(), shown.map { it.path }.toSet())
                for (b in shown) placeOf[b.id]?.let { assertEquals("seed $seed", it, title(b.path)) }
                // And no place is lost while its book is still somewhere.
                val progress = shown.groupBy({ title(it.path) }, { it.progress })
                val texts = shown.map { File(it.path).readText() }.toSet()
                for ((id, text) in lastText) {
                    if (text in texts) assertTrue("seed $seed lost $text", 0.5 in progress.getValue(placeOf.getValue(id)))
                }
                for (b in shown) if (b.id in placeOf) lastText[b.id] = File(b.path).readText()
                shown.filter { rnd.nextInt(4) == 0 }.forEach {
                    store.read(it.id, 0.5)
                    placeOf[it.id] = title(it.path)
                    lastText[it.id] = File(it.path).readText()
                }
                // Now and then books are edited where they are, copies of one the same way.
                if (rnd.nextInt(3) == 0) {
                    shown.filter { rnd.nextInt(2) == 0 }.forEach { b ->
                        val f = File(b.path)
                        f.writeText(title(b.path) + " " + "note ".repeat(rnd.nextInt(3)))
                        dated(f)
                    }
                    return@repeat
                }
                repeat(rnd.nextInt(4)) {
                    val from = File(tmp.root, spots.random(rnd))
                    val to = File(tmp.root, spots.random(rnd))
                    to.parentFile!!.mkdirs()
                    when (rnd.nextInt(3)) {
                        0 -> if (from.isFile && from != to) { to.delete(); from.renameTo(to) }
                        1 -> if (from.isFile && from != to) dated(from.copyTo(to, overwrite = true))
                        else -> from.delete()
                    }
                }
                // New books only where nothing was: content never seen before
                // in the place of a book is taken for its new edition.
                val to = File(tmp.root, spots.random(rnd))
                if (!to.exists() && shown.none { it.path == to.path }) {
                    to.parentFile!!.mkdirs()
                    to.writeText("book ${next++} ")
                    dated(to)
                }
            }
        }
    }

    @Test
    fun aRemovedBookDoesNotHideOthers() = runTest {
        val f = put("D/book.pdf", "removed one")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val id = store.byName("book.pdf").id
        store.books[id] = store.books[id]!!.copy(removed = true)
        // Moved: still removed.
        File(tmp.root, "E").mkdirs()
        f.renameTo(File(tmp.root, "E/book.pdf"))
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertTrue(store.books[id]!!.removed)
        assertEquals(1, store.books.size)
        // Another book at its path shows.
        put("E/book.pdf", "a different one, saved there")
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val other = store.books.values.single { it.id != id }
        assertFalse(other.removed)
        assertTrue(other.path.endsWith("E/book.pdf"))
        // Its file gone since a while, the user gets the removed one again: it shows.
        put("F/again.pdf", "removed one")
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertFalse(store.byName("again.pdf").removed)
    }

    @Test
    fun aCopyIsANewBookWhileTheFirstFileIsThere() = runTest {
        put("Zoo/book.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val first = store.byName("book.pdf")
        store.read(first.id, 0.5)
        // The copy may be walked before or after the first file.
        put("Aaa/copy.pdf", "same")
        put("Zzz/copy2.pdf", "same")
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(2, r.added)
        assertEquals(0, r.relinked)
        assertEquals(0.5, store.books[first.id]!!.progress, 0.0)
        assertTrue(store.books[first.id]!!.path.endsWith("Zoo/book.pdf"))
        assertEquals(0.0, store.byName("copy.pdf").progress, 0.0)
    }

    @Test
    fun twoCopiesThatMoveKeepTheirOwnRowsByName() = runTest {
        put("A/x.pdf", "same")
        put("A/y.pdf", "same")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val x = store.byName("x.pdf").id
        val y = store.byName("y.pdf").id
        store.read(y, 0.9)
        assertTrue(File(tmp.root, "A").renameTo(File(tmp.root, "B")))
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(2, r.relinked)
        assertTrue(store.books[x]!!.path.endsWith("B/x.pdf"))
        assertTrue(store.books[y]!!.path.endsWith("B/y.pdf"))
        assertEquals(0.9, store.books[y]!!.progress, 0.0)
    }

    @Test
    fun switchingBetweenDeviceAndChosenFoldersKeepsEveryRow() = runTest {
        put("Books/a.epub", "a")
        put("Books/b.pdf", "b")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val ids = store.books.keys.toSet()
        ids.forEach { store.read(it, 0.3) }
        val tree = "content://docs/tree/books"
        val chosen = listOf(document("$tree/a", "a.epub", "a", tree), document("$tree/b", "b.pdf", "b", tree))
        // Chosen folders; the files are still on the device, only not walked.
        val r1 = Scanner(store, inspector, presence).scan(chosen.asSequence())
        assertEquals(2, r1.relinked)
        assertEquals(ids, store.books.keys)
        assertTrue(store.books.values.all { it.treeUri == tree && it.progress == 0.3 && !it.missing })
        // And back to the whole device.
        val r2 = Scanner(store, inspector, presence).scan(ScanRules.walk(tmp.root))
        assertEquals(2, r2.relinked)
        assertEquals(ids, store.books.keys)
        assertTrue(store.books.values.all { it.treeUri == null && it.progress == 0.3 && !it.missing })
    }

    @Test
    fun aBookAddedFromFilesStaysAndComesBack() = runTest {
        tree()
        val store = MemoryStore()
        val scanner = Scanner(store, inspector, presence)
        scanner.scan(ScanRules.walk(tmp.root))
        val file = document("content://files/doc/1", "added.epub", "added")
        val id = scanner.add(file)!!
        store.read(id, 0.2)
        assertEquals(0, scanner.scan(ScanRules.walk(tmp.root)).missing)
        assertFalse("still there after a full scan", store.books[id]!!.missing)
        // Its document is gone: missing. It is back: shown again.
        documents.remove(file.path)
        assertEquals(1, scanner.scan(ScanRules.walk(tmp.root)).missing)
        assertTrue(store.books[id]!!.missing)
        documents[file.path] = "added"
        scanner.scan(ScanRules.walk(tmp.root))
        assertFalse(store.books[id]!!.missing)
        // Missing or removed, adding it again brings the same row back.
        store.books[id] = store.books[id]!!.copy(missing = true, removed = true)
        assertEquals(id, scanner.add(file))
        assertFalse(store.books[id]!!.missing)
        assertFalse(store.books[id]!!.removed)
        assertEquals(0.2, store.books[id]!!.progress, 0.0)
        assertEquals(9, store.books.size)
    }

    @Test
    fun aProviderThatDoesNotAnswerIsNotProofThatABookIsGone() = runTest {
        val store = MemoryStore()
        val id = Scanner(store, inspector, presence).add(document("content://cloud/1", "c.pdf", "c"))!!
        val r = Scanner(store, inspector, { null }).scan(emptySequence())
        assertEquals(0, r.missing)
        assertFalse(store.books[id]!!.missing)
    }

    @Test
    fun addingAFileTheLibraryHasIsThatBook() = runTest {
        val f = put("Books/a.epub", "a")
        val store = MemoryStore()
        val scanner = Scanner(store, inspector, presence)
        scanner.scan(ScanRules.walk(tmp.root))
        val a = store.byName("a.epub")
        store.read(a.id, 0.4)
        assertEquals(a.id, scanner.add(document("content://files/a", "a.epub", "a")))
        assertEquals("the path that works stays", a.path, store.books[a.id]!!.path)
        // Its file is gone: the row follows the picked document.
        f.delete()
        assertEquals(a.id, scanner.add(document("content://files/a", "a.epub", "a")))
        assertEquals("content://files/a", store.books[a.id]!!.path)
        assertEquals(0.4, store.books[a.id]!!.progress, 0.0)
        assertEquals(1, store.books.size)
    }

    @Test
    fun aFolderThatCannotBeListedIsNotEmpty() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val comics = File(tmp.root, "Comics")
        val withoutComics = ScanRules.walk(tmp.root).filter { !it.path.startsWith(comics.path) }.toList()
        val unlisted = Unlisted().apply { folder(comics.path) }
        val r = Scanner(store, inspector).scan(withoutComics.asSequence(), unlisted)
        assertEquals(0, r.missing)
        assertFalse(store.allFolders)
        // Access lost on the way: no sweep at all.
        assertEquals(0, Scanner(store, inspector).scan(emptySequence(), canSweep = { false }).missing)
        // The device could not be walked.
        assertEquals(0, Scanner(store, inspector).scan(emptySequence(), Unlisted().apply { allFiles() }).missing)
        assertEquals(8, Scanner(store, inspector).scan(emptySequence()).missing)
    }

    @Test
    fun theWalkReportsAFolderItCannotList() {
        val unlisted = Unlisted()
        // Listing a file gives null, as an unreadable folder does.
        val file = put("a.txt")
        assertEquals(0, ScanRules.walk(file, unlisted = unlisted).count())
        assertFalse(unlisted.isEmpty)
    }

    @Test
    fun whatTheUserDoesDuringAScanStays() = runTest {
        val f = put("Download/one.pdf")
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val id = store.byName("one.pdf").id
        f.writeText("a new edition of it")
        // Removed and read on while the scanner holds the changed file.
        val slow = Inspector { file ->
            inspector.inspect(file).also { store.books[id] = store.books[id]!!.copy(removed = true, progress = 0.8, locator = "here") }
        }
        Scanner(store, slow).scan(ScanRules.walk(tmp.root))
        val after = store.books[id]!!
        assertTrue(after.removed)
        assertEquals(0.8, after.progress, 0.0)
        assertEquals("here", after.locator)
        assertEquals(f.length(), after.size)
    }

    @Test
    fun aFileWithoutSizeOrDateIsComparedByContent() = runTest {
        val tree = "content://cloud/tree"
        val store = MemoryStore()
        fun file(content: String) = document("$tree/a", "a.pdf", content, tree, dated = false)
        Scanner(store, inspector).scan(sequenceOf(file("first")))
        assertEquals(1, Scanner(store, inspector).scan(sequenceOf(file("first"))).unchanged)
        assertEquals(1, Scanner(store, inspector).scan(sequenceOf(file("second"))).updated)
    }

    @Test
    fun aFileThatCouldNotBeReadIsLookedAtAgain() = runTest {
        put("Download/a.pdf")
        val store = MemoryStore()
        Scanner(store, { throw IllegalStateException("not now") }).scan(ScanRules.walk(tmp.root))
        assertNull(store.byName("a.pdf").title)
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals("Title of a", store.byName("a.pdf").title)
        assertEquals(1, Scanner(store, inspector).scan(ScanRules.walk(tmp.root)).unchanged)
    }

    @Test
    fun removedBooksStayRemoved() = runTest {
        tree()
        val store = MemoryStore()
        Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        val one = store.byName("one.pdf")
        store.books[one.id] = one.copy(removed = true)
        val r = Scanner(store, inspector).scan(ScanRules.walk(tmp.root))
        assertEquals(7, r.books)
        assertTrue(store.books[one.id]!!.removed)
        assertFalse(store.books[one.id]!!.missing)
    }

    @Test
    fun aFileTheEngineCannotReadIsStillListed() = runTest {
        put("Download/broken.pdf")
        val store = MemoryStore()
        val failing = Inspector { throw IllegalStateException("damaged") }
        val r = Scanner(store, failing).scan(ScanRules.walk(tmp.root))
        assertEquals(1, r.added)
        val b = store.byName("broken.pdf")
        assertNull(b.fingerprint)
        assertEquals("broken", b.displayTitle)
    }

    @Test
    fun rowsAreWrittenInBatches() = runTest {
        repeat(120) { put("Many/book$it.txt") }
        val store = MemoryStore()
        Scanner(store, inspector, batchSize = 50).scan(ScanRules.walk(tmp.root))
        assertEquals(120, store.books.size)
        assertEquals(3, store.writes)
    }
}
