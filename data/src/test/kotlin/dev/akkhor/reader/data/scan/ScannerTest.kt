package dev.akkhor.reader.data.scan

import dev.akkhor.reader.data.db.BookEntity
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

        override suspend fun rows() = books.values.map { ScanRow(it.id, it.path, it.size, it.mtime, it.fingerprint, it.missing, it.removed) }
        override suspend fun get(id: Long) = books[id]
        override suspend fun missingTwin(fingerprint: String, size: Long) =
            books.values.firstOrNull { it.missing && it.fingerprint == fingerprint && it.size == size }
        override suspend fun write(inserts: List<BookEntity>, updates: List<BookEntity>) {
            writes++
            for (b in inserts) {
                if (books.values.any { it.path == b.path }) continue
                val id = nextId++
                books[id] = b.copy(id = id)
            }
            for (b in updates) books[b.id] = b
        }
        override suspend fun markMissing(ids: List<Long>) {
            ids.forEach { id -> books[id]?.let { books[id] = it.copy(missing = true) } }
        }
        override suspend fun saveFolders(folders: List<FolderEntity>) {
            this.folders = folders
        }
        fun byName(name: String) = books.values.single { it.name == name }
    }

    /** Fingerprint is the content's hash; a file named *.drm.epub is protected. */
    private val inspector = Inspector { f ->
        val bytes = if (f.treeUri == null) File(f.path).readBytes() else ByteArray(0)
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
        // A partial scan marks nothing missing.
        File(tmp.root, "Download").deleteRecursively()
        val partial = Scanner(store, inspector).scan(emptySequence(), full = false)
        assertEquals(0, partial.missing)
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
