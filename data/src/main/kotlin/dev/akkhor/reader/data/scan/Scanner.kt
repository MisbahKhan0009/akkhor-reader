package dev.akkhor.reader.data.scan

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.FolderEntity
import dev.akkhor.reader.data.db.ScanRow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** What the engine says about a file, without opening the book. */
data class Inspection(
    val fingerprint: String?,
    /** The engine's format id; null when it could not tell. */
    val formatId: String?,
    val supported: Boolean,
    val isProtected: Boolean,
    val needsPassword: Boolean,
    val title: String?,
    val authors: List<String>,
    val language: String?,
    val hasCover: Boolean,
)

/** Looks at a file: fingerprint and peek (both read only its ends and metadata). */
fun interface Inspector {
    /** Throws when the file cannot be read at all; the book is still listed. */
    suspend fun inspect(file: FoundFile): Inspection
}

/** Where the scanner keeps books: Room in the app, a map in tests. */
interface ScanStore {
    suspend fun rows(): List<ScanRow>
    suspend fun get(id: Long): BookEntity?
    suspend fun missingTwin(fingerprint: String, size: Long): BookEntity?

    /** One transaction per batch. */
    suspend fun write(inserts: List<BookEntity>, updates: List<BookEntity>)
    suspend fun markMissing(ids: List<Long>)
    suspend fun saveFolders(folders: List<FolderEntity>)
}

/** Counts while a scan runs; they only grow. */
data class ScanProgress(val books: Int, val folders: Int, val done: Boolean = false)

/** The end of a scan. */
data class ScanResult(
    val books: Int,
    val folders: Int,
    val added: Int,
    val updated: Int,
    val unchanged: Int,
    val relinked: Int,
    val missing: Int,
    /** Book folders by number of books, most first: O05's top three. */
    val topFolders: List<Pair<String, Int>>,
)

/**
 * The scan (docs/phases/A2.md): for each found file, skips it when size
 * and mtime match its row; otherwise fingerprints and peeks it. A new
 * file whose size and fingerprint match a missing book relinks that book
 * (the file moved). Rows are written in batches of [batchSize]. After a
 * [full] scan, books not seen are marked missing, never deleted.
 */
class Scanner(
    private val store: ScanStore,
    private val inspector: Inspector,
    private val now: () -> Long = System::currentTimeMillis,
    private val batchSize: Int = 50,
) {
    suspend fun scan(
        files: Sequence<FoundFile>,
        full: Boolean = true,
        onProgress: (ScanProgress) -> Unit = {},
    ): ScanResult {
        val rows = store.rows()
        val byPath = rows.associateBy { it.path }
        val seen = HashSet<Long>()
        val relinkedIds = HashSet<Long>()
        val inserts = ArrayList<BookEntity>()
        val updates = ArrayList<BookEntity>()
        // Folder key to (label, books shown).
        val folders = LinkedHashMap<String, Pair<String, Int>>()
        var books = 0
        var added = 0
        var updated = 0
        var unchanged = 0
        var relinked = 0

        suspend fun flush() {
            if (inserts.isEmpty() && updates.isEmpty()) return
            store.write(inserts.toList(), updates.toList())
            inserts.clear()
            updates.clear()
        }

        fun count(file: FoundFile) {
            books++
            val (label, n) = folders[file.folderKey] ?: (file.folder to 0)
            folders[file.folderKey] = label to n + 1
            onProgress(ScanProgress(books, folders.size))
        }

        for (file in files) {
            currentCoroutineContext().ensureActive()
            val row = byPath[file.path]
            if (row != null) {
                seen += row.id
                if (row.removed) continue
                if (row.size == file.size && row.mtime == file.mtime && !row.missing) {
                    unchanged++
                    count(file)
                    continue
                }
                val old = store.get(row.id) ?: continue
                val look = inspectOrNull(file)
                updates += refreshed(old, file, look)
                updated++
                count(file)
            } else {
                val look = inspectOrNull(file)
                val twin = look?.fingerprint
                    ?.let { store.missingTwin(it, file.size) }
                    ?.takeIf { it.id !in relinkedIds && it.id !in seen }
                if (twin != null) {
                    relinkedIds += twin.id
                    seen += twin.id
                    updates += refreshed(twin, file, look).copy(missing = false)
                    relinked++
                } else {
                    inserts += created(file, look)
                    added++
                }
                count(file)
            }
            if (inserts.size + updates.size >= batchSize) flush()
        }
        flush()

        var missing = 0
        if (full) {
            val gone = rows.filter { it.id !in seen && !it.missing }.map { it.id }
            if (gone.isNotEmpty()) store.markMissing(gone)
            missing = gone.size
        }
        val scannedAt = now()
        // Only a full scan knows every folder; a single added file leaves them alone.
        if (full) store.saveFolders(folders.map { (key, v) -> FolderEntity(path = key, label = v.first, bookCount = v.second, lastScan = scannedAt) })
        onProgress(ScanProgress(books, folders.size, done = true))
        return ScanResult(
            books = books,
            folders = folders.size,
            added = added,
            updated = updated,
            unchanged = unchanged,
            relinked = relinked,
            missing = missing,
            topFolders = folders.values.sortedByDescending { it.second }.map { it.first to it.second },
        )
    }

    private suspend fun inspectOrNull(file: FoundFile): Inspection? = try {
        inspector.inspect(file)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        // Listed anyway; opening it shows what is wrong (X02, X05).
        null
    }

    private fun created(file: FoundFile, look: Inspection?): BookEntity = BookEntity(
        path = file.path,
        treeUri = file.treeUri,
        name = file.name,
        folder = file.folder,
        format = ScanRules.storedFormat(file.extFormat, look?.formatId),
        size = file.size,
        mtime = file.mtime,
        fingerprint = look?.fingerprint,
        supported = supported(file, look),
        isProtected = look?.isProtected ?: false,
        passwordNeeded = look?.needsPassword ?: false,
        title = look?.title?.takeIf { it.isNotBlank() },
        authors = look?.authors?.takeIf { it.isNotEmpty() }?.joinToString("\n"),
        language = look?.language,
        hasCover = look?.hasCover ?: false,
        addedAt = now(),
    )

    /** A changed file keeps its reading state; what the file says is read again and its cover is made again. */
    private fun refreshed(old: BookEntity, file: FoundFile, look: Inspection?): BookEntity {
        val sameContent = look?.fingerprint != null && look.fingerprint == old.fingerprint
        return old.copy(
            path = file.path,
            treeUri = file.treeUri,
            name = file.name,
            folder = file.folder,
            format = ScanRules.storedFormat(file.extFormat, look?.formatId),
            size = file.size,
            mtime = file.mtime,
            fingerprint = look?.fingerprint ?: old.fingerprint,
            supported = supported(file, look),
            isProtected = look?.isProtected ?: old.isProtected,
            passwordNeeded = look?.needsPassword ?: old.passwordNeeded,
            title = look?.title?.takeIf { it.isNotBlank() } ?: old.title,
            authors = look?.authors?.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: old.authors,
            language = look?.language ?: old.language,
            hasCover = look?.hasCover ?: old.hasCover,
            coverFile = if (sameContent) old.coverFile else null,
            coverTint = if (sameContent) old.coverTint else null,
            missing = false,
        )
    }

    private fun supported(file: FoundFile, look: Inspection?): Boolean =
        file.extFormat !in ScanRules.NAMED_ONLY && (look?.supported ?: true)
}
