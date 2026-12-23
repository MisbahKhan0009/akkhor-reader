package dev.akkhor.reader.data.scan

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookFileUpdate
import dev.akkhor.reader.data.db.BookStatus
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

/** Asks whether one file is still there, without a walk: books added from Files, and the old place of a moved book. */
fun interface Presence {
    /** True or false when it is known; null when nobody can tell now (no access, a provider that does not answer). */
    suspend fun isThere(path: String): Boolean?
}

/** Where the scanner keeps books: Room in the app, a map in tests. */
interface ScanStore {
    suspend fun rows(): List<ScanRow>
    suspend fun get(id: Long): BookEntity?

    /** One transaction per batch. [contentChanged]: rows whose cover and lengths have to be made again. */
    suspend fun write(inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>)

    /**
     * Moves in one transaction: the rows in [leaving] give up their paths
     * first, so two books can trade paths and a new book can take one.
     */
    suspend fun writeMoves(leaving: Collection<Long>, inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>)

    /**
     * Gives the file of [copy] to [reader], a book whose own file is gone,
     * and drops the row of [copy], which has nothing of its own but its
     * shelves, and those are joined. Both rows are read again in the same
     * transaction: false, and nothing changes, unless [copy] has its
     * file, was never opened and still holds the content [fingerprint].
     */
    suspend fun adopt(reader: Long, copy: Long, fingerprint: String): Boolean
    suspend fun setMissing(ids: List<Long>, missing: Boolean)

    /** Back in the library: neither missing nor removed. */
    suspend fun bringBack(id: Long)
    suspend fun byPath(path: String): Long?

    /** The folders found; [all] when the walk saw every one of them. */
    suspend fun saveFolders(folders: List<FolderEntity>, all: Boolean)
}

/**
 * What a walk could not list. An unreadable folder is not an empty one:
 * books under it keep their state at the end of the scan.
 */
class Unlisted {
    private val folders = LinkedHashSet<String>()
    private val trees = LinkedHashSet<String>()
    private var allFiles = false

    val isEmpty: Boolean get() = folders.isEmpty() && trees.isEmpty() && !allFiles

    fun folder(path: String) {
        folders += path.trimEnd('/')
    }

    /** A chosen folder that did not answer in full: which books are under the silent part cannot be told, so all of it counts. */
    fun tree(uri: String) {
        trees += uri
    }

    /** The device could not be walked at all. */
    fun allFiles() {
        allFiles = true
    }

    fun covers(row: ScanRow): Boolean = when {
        row.treeUri != null -> row.treeUri in trees
        row.isDocument -> false
        else -> allFiles || folders.any { row.path.startsWith("$it/") }
    }
}

/** A book added from Files: a document of its own, in no walked folder. */
internal val ScanRow.isDocument: Boolean get() = treeUri == null && path.startsWith("content:")

/** A removed book whose file was already gone does not claim a new file: the user got that one again. */
private val ScanRow.canReturn: Boolean get() = !(removed && missing)

private val ScanRow.wasRead: Boolean get() = openedAt != null || status != BookStatus.NEW

/** Whether the row holds anything of the user's: reading, or a shelf. */
private val ScanRow.wasUsed: Boolean get() = wasRead || shelved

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
 * The scan (docs/phases/A2.md). A file whose size and date match its row
 * is skipped; otherwise it is fingerprinted and peeked. A file without a
 * row is a new book, unless its content is that of a book whose own file
 * is not seen in this scan: then the book moved, and its row (place,
 * status, shelves) follows the file. That can only be told once the walk
 * has ended, so such files wait until then; everything else is written
 * in batches of [batchSize] while the scan runs.
 *
 * A path alone does not make a book: when a known path holds other
 * content, and the old content is found elsewhere, the row follows its
 * content and the path gets a book of its own. A book edited where it is
 * keeps its row.
 *
 * At the end, books not seen are marked missing, never deleted, except
 * under folders that could not be listed ([Unlisted]).
 */
class Scanner(
    private val store: ScanStore,
    private val inspector: Inspector,
    private val presence: Presence = Presence { null },
    private val now: () -> Long = System::currentTimeMillis,
    private val batchSize: Int = 50,
) {
    /**
     * Scans [files], all there are. [unlisted] is filled by the walk while
     * [files] is read. [canSweep] is asked at the end: false when access was
     * lost on the way, and then nothing is marked missing.
     */
    suspend fun scan(
        files: Sequence<FoundFile>,
        unlisted: Unlisted = Unlisted(),
        canSweep: () -> Boolean = { true },
        onProgress: (ScanProgress) -> Unit = {},
    ): ScanResult {
        val rows = store.rows()
        val byPath = rows.associateBy { it.path }
        val byContent = rows.filter { it.fingerprint != null }.groupBy { it.fingerprint }
        val seenPaths = HashSet<String>()
        val seen = HashSet<Long>()
        val back = ArrayList<Long>()
        // Files whose row is decided once the walk is over; true when a row already has their path.
        val waiting = ArrayList<Pair<FoundFile, Inspection>>()
        val taken = HashMap<FoundFile, ScanRow>()
        val seenFiles = HashSet<Long>()
        // Removed books whose file is still there: not shown, but a read copy can go on in one.
        val hidden = HashSet<Long>()
        val inserts = ArrayList<BookEntity>()
        val updates = ArrayList<BookFileUpdate>()
        val contentChanged = ArrayList<Long>()
        // Folder key to (label, books shown).
        val folders = LinkedHashMap<String, Pair<String, Int>>()
        var books = 0
        var added = 0
        var updated = 0
        var unchanged = 0
        var relinked = 0

        suspend fun flush(least: Int = 1) {
            if (inserts.size + updates.size < least) return
            store.write(inserts.toList(), updates.toList(), contentChanged.toList())
            inserts.clear()
            updates.clear()
            contentChanged.clear()
        }

        fun count(file: FoundFile) {
            books++
            val (label, n) = folders[file.folderKey] ?: (file.folder to 0)
            folders[file.folderKey] = label to n + 1
            onProgress(ScanProgress(books, folders.size))
        }

        suspend fun refresh(id: Long, file: FoundFile, look: Inspection?): Boolean {
            val old = store.get(id) ?: return false
            updates += refreshed(old, file, look)
            if (look?.fingerprint != null && look.fingerprint != old.fingerprint) contentChanged += id
            return true
        }

        for (file in files) {
            currentCoroutineContext().ensureActive()
            // A folder chosen inside another one is walked twice.
            if (!seenPaths.add(file.path)) continue
            val row = byPath[file.path]
            if (row != null) {
                val undisturbed = row.fingerprint != null && file.isDated && row.size == file.size && row.mtime == file.mtime
                if (row.removed && undisturbed) {
                    seen += row.id
                    hidden += row.id
                    if (row.missing) back += row.id
                    continue
                }
                // Without a fingerprint the file could not be read last time: it is tried again.
                if (!row.missing && undisturbed) {
                    seen += row.id
                    seenFiles += row.id
                    unchanged++
                    count(file)
                    continue
                }
                val look = inspectOrNull(file)
                // Other content; or a book back at its place, which a copy read since may have more right to.
                val returns = row.missing && !row.removed
                if (look?.fingerprint != null && row.fingerprint != null && (look.fingerprint != row.fingerprint || returns)) {
                    waiting += file to look
                    taken[file] = row
                    count(file)
                    continue
                }
                seen += row.id
                if (row.removed) {
                    hidden += row.id
                    if (row.missing) back += row.id
                    continue
                }
                seenFiles += row.id
                val same = look?.fingerprint == null || (!file.isDated && look.fingerprint == row.fingerprint)
                if (!row.missing && same) {
                    // Unreadable just now, or no date to go by and the same content.
                    unchanged++
                } else if (refresh(row.id, file, look)) {
                    updated++
                } else {
                    continue
                }
                count(file)
            } else {
                val look = inspectOrNull(file)
                if (look?.fingerprint != null && byContent[look.fingerprint].orEmpty().any { it.id !in seen && it.canReturn }) {
                    waiting += file to look
                } else {
                    inserts += created(file, look)
                    added++
                }
                count(file)
            }
            flush(batchSize)
        }

        // The walk is over: a book not seen by now has moved, or is gone.
        fun match(file: FoundFile, look: Inspection, sameName: Boolean): ScanRow? =
            byContent[look.fingerprint].orEmpty()
                .filter { it.id !in seen && it.canReturn && (!sameName || (it.name == file.name && !it.missing && !it.removed)) }
                .maxWithOrNull(compareBy<ScanRow> { !it.removed }.thenBy { it.openedAt ?: 0L }.thenBy { !it.missing }.thenByDescending { it.id })
        val moved = HashMap<FoundFile, ScanRow>()
        for (sameName in listOf(true, false)) {
            for ((file, look) in waiting) {
                if (file in moved) continue
                val row = match(file, look, sameName) ?: continue
                seen += row.id
                moved[file] = row
            }
        }
        flush()

        moved.values.forEach { if (!it.removed) seenFiles += it.id }
        // Rows whose old content is on the phone; settled before any is decided, so the order of the walk does not matter.
        val holds = HashSet(seenFiles)
        val promised = HashSet<Long>()

        /**
         * Whether the path of [row] holds another book now, not a new
         * edition of its own. A wrong "yes" can hide a reading place, so
         * it needs a sign: the old content is there as a book of its own,
         * or the new content is a book the library knew. Then the titles
         * decide. Without titles it is another book only when an unread
         * copy can go on with the place.
         */
        suspend fun isAnother(row: ScanRow, look: Inspection): Boolean {
            if (row.missing) return true
            val copies = byContent[row.fingerprint].orEmpty().filter { it.id != row.id && it.id in holds }
            val known = byContent[look.fingerprint].orEmpty().any { it.id != row.id }
            if (copies.isEmpty() && !known) return false
            val old = store.get(row.id)?.title?.trim().orEmpty()
            val new = look.title?.trim().orEmpty()
            val free = copies.firstOrNull { !it.wasRead && it.id !in promised }
            val canGoOn = free != null || !row.wasUsed
            val another = if (old.isNotEmpty() && new.isNotEmpty()) {
                // A new title on content nobody knew can be the same book with its title corrected.
                !old.equals(new, ignoreCase = true) && (canGoOn || known)
            } else {
                canGoOn
            }
            if (another && free != null) promised += free.id
            return another
        }

        // Rows that lose their path: moved ones, and those whose path now holds another book.
        val leaving = HashSet<Long>()
        for ((file, look) in waiting) {
            val row = moved[file]
            val before = taken[file]
            if (row != null) {
                if (refresh(row.id, file, look)) {
                    leaving += row.id
                    relinked++
                    if (!row.removed) seenFiles += row.id
                }
            } else if (before != null && before.id !in seen && !before.removed && !isAnother(before, look)) {
                seen += before.id
                seenFiles += before.id
                refresh(before.id, file, look)
                updated++
            } else {
                // A new book, also where a removed one or one that moved used to be.
                inserts += created(file, look)
                added++
            }
            if (before != null && before.id !in seen) leaving += before.id
        }
        if (inserts.isNotEmpty() || updates.isNotEmpty()) {
            store.writeMoves(leaving, inserts.toList(), updates.toList(), contentChanged.toList())
            inserts.clear()
            updates.clear()
            contentChanged.clear()
        }

        var missing = 0
        // Rows whose file is gone, and copies that gave theirs away.
        val lost = HashSet<Long>(leaving.filter { it !in seen })
        val adopted = HashSet<Long>()
        if (canSweep()) {
            val gone = ArrayList<Long>()
            for (row in rows) {
                if (row.id in seen) continue
                if (row.isDocument) {
                    currentCoroutineContext().ensureActive()
                    val there = presence.isThere(row.path)
                    if (there == true) {
                        if (row.missing) back += row.id
                        // Added from Files: shown, and counted, where it is.
                        if (!row.removed) books++
                    } else if (there == false && !row.missing) {
                        gone += row.id
                    }
                } else if (!row.missing && !unlisted.covers(row)) {
                    gone += row.id
                }
            }
            if (gone.isNotEmpty()) store.setMissing(gone, true)
            missing = gone.size
            lost += gone
        }
        // A copy scanned while the first file was still there has a row of
        // its own. Once the first file is gone, an unread copy is the book:
        // its file goes to the row that was read. The store looks at both
        // rows again before it hands anything over.
        for (row in rows.sortedByDescending { it.openedAt ?: -1L }) {
            if (!row.wasUsed || row.removed || row.fingerprint == null || row.id in seen || row.id in back) continue
            if (row.id !in lost && !row.missing) continue
            val copies = byContent[row.fingerprint].orEmpty().filter { (it.id in seenFiles || it.id in hidden) && it.id != row.id && it.id !in adopted }
                .sortedBy { it.removed }
            val copy = copies.firstOrNull { store.adopt(row.id, it.id, row.fingerprint) } ?: continue
            adopted += copy.id
            relinked++
            if (row.id in lost && missing > 0) missing--
        }
        if (back.isNotEmpty()) store.setMissing(back, false)
        val scannedAt = now()
        store.saveFolders(
            folders.map { (key, v) -> FolderEntity(path = key, label = v.first, bookCount = v.second, lastScan = scannedAt) },
            all = unlisted.isEmpty && canSweep(),
        )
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

    /**
     * One book the user picked in Files, and its row's id. A book the
     * library already has comes back as it was, also when it was missing or
     * removed, and never twice: the same content under another path is the
     * same book, and its row follows the pick when the old file is gone.
     */
    suspend fun add(file: FoundFile): Long? {
        val look = inspectOrNull(file)
        val own = store.byPath(file.path)
        if (own != null) {
            store.get(own)?.let { old -> writeOne(old, file, look) }
            store.bringBack(own)
            return own
        }
        val twins = if (look?.fingerprint == null) emptyList() else store.rows().filter { it.fingerprint == look.fingerprint }
        val twin = twins.maxWithOrNull(compareBy<ScanRow> { !it.missing }.thenBy { !it.removed }.thenBy { it.openedAt ?: 0L })
        if (twin != null) {
            if (twin.missing || presence.isThere(twin.path) == false) {
                store.get(twin.id)?.let { old -> writeOne(old, file, look) }
            }
            store.bringBack(twin.id)
            return twin.id
        }
        store.write(listOf(created(file, look)), emptyList(), emptyList())
        return store.byPath(file.path)
    }

    private suspend fun writeOne(old: BookEntity, file: FoundFile, look: Inspection?) {
        val changed = look?.fingerprint != null && look.fingerprint != old.fingerprint
        store.write(emptyList(), listOf(refreshed(old, file, look)), if (changed) listOf(old.id) else emptyList())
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

    /** What the file says now, for the row [old]; what it no longer says stays as it was. */
    private fun refreshed(old: BookEntity, file: FoundFile, look: Inspection?) = BookFileUpdate(
        id = old.id,
        path = file.path,
        treeUri = file.treeUri,
        name = file.name,
        folder = file.folder,
        format = ScanRules.storedFormat(file.extFormat, look?.formatId),
        // A file that could not be read keeps its old size and date, so the next scan looks again.
        size = if (look != null) file.size else old.size,
        mtime = if (look != null) file.mtime else old.mtime,
        fingerprint = look?.fingerprint ?: old.fingerprint,
        supported = supported(file, look),
        isProtected = look?.isProtected ?: old.isProtected,
        passwordNeeded = look?.needsPassword ?: old.passwordNeeded,
        // Once the engine could look inside, only what it says counts: an old title may be another book's.
        title = if (look?.formatId != null) look.title?.takeIf { it.isNotBlank() } else old.title,
        authors = if (look?.formatId != null) look.authors.takeIf { it.isNotEmpty() }?.joinToString("\n") else old.authors,
        language = if (look?.formatId != null) look.language else old.language,
        hasCover = look?.hasCover ?: old.hasCover,
    )

    private fun supported(file: FoundFile, look: Inspection?): Boolean =
        file.extFormat !in ScanRules.NAMED_ONLY && (look?.supported ?: true)
}
