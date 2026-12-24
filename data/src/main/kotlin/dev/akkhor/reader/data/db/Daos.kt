package dev.akkhor.reader.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Lists of ids go to SQLite in parts of this size: before Android 11 a
 * statement takes at most 999 values, and Room does not split them.
 */
internal const val ID_PART = 500

/** What the scanner needs to skip an unchanged file or recognise a moved one. */
data class ScanRow(
    val id: Long,
    val path: String,
    @ColumnInfo(name = "tree_uri") val treeUri: String?,
    val name: String,
    val size: Long,
    val mtime: Long,
    val fingerprint: String?,
    @ColumnInfo(name = "opened_at") val openedAt: Long?,
    val status: String,
    /** On any shelf. */
    val shelved: Boolean,
    val missing: Boolean,
    val removed: Boolean,
)

@Dao
abstract class BookDao {
    /** Every book on show (not missing, not removed); sorting happens in Kotlin (grapheme-aware titles). */
    @Query("SELECT * FROM book WHERE missing = 0 AND removed = 0")
    abstract fun observeLibrary(): Flow<List<BookEntity>>

    @Query("SELECT * FROM book WHERE id = :id")
    abstract fun observe(id: Long): Flow<BookEntity?>

    @Query("SELECT * FROM book WHERE id = :id")
    abstract suspend fun get(id: Long): BookEntity?

    @Query("SELECT * FROM book WHERE path = :path")
    abstract suspend fun byPath(path: String): BookEntity?

    // --- the scanner -----------------------------------------------------

    @Query("SELECT id, path, tree_uri, name, size, mtime, fingerprint, opened_at, status, EXISTS (SELECT 1 FROM book_shelf WHERE book_id = book.id) AS shelved, missing, removed FROM book")
    abstract suspend fun scanRows(): List<ScanRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(books: List<BookEntity>): List<Long>

    /** Only the file's columns ([BookFileUpdate]). A path another row took meanwhile is left for the next scan. */
    @Update(entity = BookEntity::class, onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun updateFiles(files: List<BookFileUpdate>)

    /** The file's content changed: its cover, length and page counts are made again. The place in it stays. */
    @Query("UPDATE book SET cover_file = NULL, cover_tint = NULL, pages = NULL, length_chars = NULL, layout_key = NULL, screen_counts = NULL, page = NULL, page_total = NULL WHERE id = :id")
    abstract suspend fun clearDerived(id: Long)

    /** One batch of the scanner in one transaction: cards appear while the scan runs. */
    @Transaction
    open suspend fun writeBatch(inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long> = emptyList()) {
        if (inserts.isNotEmpty()) insert(inserts)
        if (updates.isNotEmpty()) updateFiles(updates)
        contentChanged.forEach { clearDerived(it) }
    }

    @Query("UPDATE book SET path = 'moved:' || id, missing = 1 WHERE id IN (:ids)")
    protected abstract suspend fun leavePathPart(ids: List<Long>)

    /** Books that change places: the rows in [leaving] free their paths before anything takes one. */
    @Transaction
    open suspend fun writeMoves(leaving: Collection<Long>, inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>) {
        leaving.chunked(ID_PART).forEach { leavePathPart(it) }
        writeBatch(emptyList(), updates, contentChanged)
        writeBatch(inserts, emptyList())
    }

    @Query("INSERT OR IGNORE INTO book_shelf (book_id, shelf_id) SELECT :to, shelf_id FROM book_shelf WHERE book_id = :from")
    abstract suspend fun copyShelves(from: Long, to: Long)

    /** See ScanStore.adopt. */
    @Transaction
    open suspend fun adopt(reader: Long, copy: Long, fingerprint: String): Boolean {
        val c = get(copy) ?: return false
        val r = get(reader) ?: return false
        val unread = c.openedAt == null && c.status == BookStatus.NEW
        if (!unread || c.missing || c.fingerprint != fingerprint || r.fingerprint != fingerprint || r.removed) return false
        leavePathPart(listOf(reader, copy))
        updateFiles(
            listOf(
                BookFileUpdate(
                    reader, c.path, c.treeUri, c.name, c.folder, c.format, c.size, c.mtime, c.fingerprint, c.supported,
                    c.isProtected, c.passwordNeeded, c.title, c.authors, c.language, c.hasCover,
                ),
            ),
        )
        copyShelves(copy, reader)
        deletePart(listOf(copy))
        return true
    }

    @Query("UPDATE book SET missing = :missing WHERE id IN (:ids)")
    protected abstract suspend fun setMissingPart(ids: List<Long>, missing: Boolean)

    @Transaction
    open suspend fun setMissing(ids: List<Long>, missing: Boolean) = ids.chunked(ID_PART).forEach { setMissingPart(it, missing) }

    /** Added again from Files: back in the library whatever it was before. */
    @Query("UPDATE book SET missing = 0, removed = 0 WHERE id = :id")
    abstract suspend fun bringBack(id: Long)

    @Query("SELECT COUNT(*) FROM book WHERE missing = 0 AND removed = 0")
    abstract fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM book WHERE missing = 0 AND removed = 0")
    abstract suspend fun count(): Int

    // --- covers ------------------------------------------------------------

    /** Books that can show a cover and have none made yet, the ones read last first. */
    @Query("SELECT id FROM book WHERE missing = 0 AND removed = 0 AND cover_file IS NULL ORDER BY opened_at DESC, added_at DESC")
    abstract suspend fun needingCovers(): List<Long>

    /** Stores a cover drawn from the content with [fingerprint]; nothing happens when the file changed meanwhile. */
    @Query("UPDATE book SET cover_file = :file, cover_tint = :tint WHERE id = :id AND fingerprint IS :fingerprint")
    abstract suspend fun setCover(id: Long, fingerprint: String?, file: String, tint: Int?)

    /** How many books use this cover: copies of one book share it. */
    @Query("SELECT COUNT(*) FROM book WHERE cover_file = :file")
    abstract suspend fun coverUsers(file: String): Int

    @Query("SELECT DISTINCT cover_file FROM book WHERE cover_file IS NOT NULL AND cover_file != ''")
    abstract suspend fun coverFiles(): List<String>

    @Query("UPDATE book SET cover_file = NULL WHERE cover_file = :file")
    abstract suspend fun forgetCover(file: String)

    @Query("UPDATE book SET pages = :pages, length_chars = :length WHERE id = :id")
    abstract suspend fun setLength(id: Long, pages: Int?, length: Int?)

    // --- the user's columns --------------------------------------------------

    @Query("UPDATE book SET status = :status, finished_at = :finishedAt, progress = CASE WHEN :status = 'new' THEN 0 ELSE progress END, locator = CASE WHEN :status = 'new' THEN NULL ELSE locator END, page = CASE WHEN :status = 'new' THEN NULL ELSE page END, page_total = CASE WHEN :status = 'new' THEN NULL ELSE page_total END WHERE id IN (:ids)")
    protected abstract suspend fun setStatusPart(ids: List<Long>, status: String, finishedAt: Long?)

    /** Mark finished or unread (L04, L05). An unread book starts from the beginning. */
    @Transaction
    open suspend fun setStatus(ids: List<Long>, status: String, finishedAt: Long?) =
        ids.chunked(ID_PART).forEach { setStatusPart(it, status, finishedAt) }

    @Update(entity = BookEntity::class)
    protected abstract suspend fun updateStatus(rows: List<BookStatusUpdate>)

    /** Undo of [setStatus]: only what it changed goes back to what [rows] held. */
    @Transaction
    open suspend fun restoreStatus(rows: List<BookEntity>) =
        updateStatus(rows.map { BookStatusUpdate(it.id, it.status, it.progress, it.locator, it.finishedAt, it.page, it.pageTotal) })

    @Query("UPDATE book SET removed = :removed WHERE id IN (:ids)")
    protected abstract suspend fun setRemovedPart(ids: List<Long>, removed: Boolean)

    @Transaction
    open suspend fun setRemoved(ids: List<Long>, removed: Boolean) = ids.chunked(ID_PART).forEach { setRemovedPart(it, removed) }

    @Query("SELECT * FROM book WHERE id IN (:ids)")
    protected abstract suspend fun getPart(ids: List<Long>): List<BookEntity>

    @Transaction
    open suspend fun getAll(ids: List<Long>): List<BookEntity> = ids.chunked(ID_PART).flatMap { getPart(it) }

    @Query("DELETE FROM book WHERE id IN (:ids)")
    protected abstract suspend fun deletePart(ids: List<Long>)

    @Transaction
    open suspend fun delete(ids: List<Long>) = ids.chunked(ID_PART).forEach { deletePart(it) }

    // --- the reader ----------------------------------------------------------

    /** The book was opened: it leads the Library's Recent order and its hero card. */
    @Query("UPDATE book SET opened_at = :now, status = CASE WHEN status = 'new' THEN 'reading' ELSE status END WHERE id = :id")
    abstract suspend fun markOpened(id: Long, now: Long)

    /** Where the reader is, and the [page] of [total] it showed there, when known. A finished book stays finished while it is read again. */
    @Query("UPDATE book SET locator = :locator, progress = :progress, page = :page, page_total = :total, status = CASE WHEN status = 'new' THEN 'reading' ELSE status END WHERE id = :id")
    abstract suspend fun savePosition(id: Long, locator: String, progress: Double, page: Int? = null, total: Int? = null)

    /** The page of the place that is saved already: its pages were counted after it. */
    @Query("UPDATE book SET page = :page, page_total = :total WHERE id = :id")
    abstract suspend fun setPage(id: Long, page: Int, total: Int)

    @Query("UPDATE book SET appearance = :appearance WHERE id = :id")
    abstract suspend fun setAppearance(id: Long, appearance: String?)

    @Query("UPDATE book SET layout_key = :layoutKey, screen_counts = :counts WHERE id = :id")
    abstract suspend fun setScreenCounts(id: Long, layoutKey: String, counts: String)
}

@Dao
abstract class ShelfDao {
    @Query(
        """
        SELECT s.id, s.name, s.position, s.auto, s.enabled,
            (SELECT COUNT(*) FROM book_shelf bs JOIN book b ON b.id = bs.book_id
             WHERE bs.shelf_id = s.id AND b.missing = 0 AND b.removed = 0) AS count
        FROM shelf s ORDER BY s.position
        """,
    )
    abstract fun observeShelves(): Flow<List<ShelfCount>>

    @Query("SELECT * FROM shelf ORDER BY position")
    abstract suspend fun all(): List<ShelfEntity>

    @Query("SELECT * FROM book_shelf")
    abstract fun observeMembership(): Flow<List<BookShelfEntity>>

    @Query("SELECT * FROM book_shelf WHERE book_id IN (:bookIds)")
    protected abstract suspend fun membershipPart(bookIds: List<Long>): List<BookShelfEntity>

    @Transaction
    open suspend fun membership(bookIds: List<Long>): List<BookShelfEntity> = bookIds.chunked(ID_PART).flatMap { membershipPart(it) }

    @Insert
    abstract suspend fun insert(shelf: ShelfEntity): Long

    @Update
    abstract suspend fun update(shelves: List<ShelfEntity>)

    @Query("UPDATE shelf SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM shelf WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM shelf")
    abstract suspend fun nextPosition(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun link(rows: List<BookShelfEntity>)

    @Query("DELETE FROM book_shelf WHERE shelf_id = :shelfId AND book_id IN (:bookIds)")
    protected abstract suspend fun unlinkPart(shelfId: Long, bookIds: List<Long>)

    @Query("DELETE FROM book_shelf WHERE book_id IN (:bookIds)")
    protected abstract suspend fun unlinkAllPart(bookIds: List<Long>)

    /** Switches an automatic shelf on or off (L10). */
    @Query("UPDATE shelf SET enabled = :enabled WHERE id = :id")
    abstract suspend fun setEnabled(id: Long, enabled: Boolean)

    /** Makes the automatic shelves that are not there yet: key ([AutoShelf]) to name, in this order. */
    @Transaction
    open suspend fun ensureAuto(names: Map<String, String>, enabled: Boolean = true) {
        val have = all().mapNotNull { it.auto }.toSet()
        for ((key, name) in names) {
            if (key !in have) insert(ShelfEntity(name = name, position = nextPosition(), auto = key, enabled = enabled))
        }
    }

    /** A new custom shelf at the end. */
    @Transaction
    open suspend fun create(name: String): Long = insert(ShelfEntity(name = name, position = nextPosition()))

    /** New order of shelves (L10 drag): ids in their new order. */
    @Transaction
    open suspend fun reorder(ids: List<Long>) {
        val byId = all().associateBy { it.id }
        update(ids.mapIndexedNotNull { i, id -> byId[id]?.copy(position = i) })
    }

    /**
     * L11 in one transaction: [add] shelves get every book, [remove]
     * shelves lose them. Returns the membership before, for Undo.
     */
    @Transaction
    open suspend fun applyShelves(bookIds: List<Long>, add: List<Long>, remove: List<Long>): List<BookShelfEntity> {
        val before = membership(bookIds)
        link(add.flatMap { s -> bookIds.map { BookShelfEntity(it, s) } })
        remove.forEach { shelf -> bookIds.chunked(ID_PART).forEach { unlinkPart(shelf, it) } }
        return before
    }

    /** Undo of [applyShelves]: the books' membership as it was. */
    @Transaction
    open suspend fun restoreMembership(bookIds: List<Long>, before: List<BookShelfEntity>) {
        bookIds.chunked(ID_PART).forEach { unlinkAllPart(it) }
        link(before)
    }

    /** Undo of a deleted shelf: the shelf and its books come back. */
    @Transaction
    open suspend fun restoreShelf(shelf: ShelfEntity, rows: List<BookShelfEntity>) {
        insertWithId(shelf)
        link(rows)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertWithId(shelf: ShelfEntity)

    @Query("SELECT * FROM book_shelf WHERE shelf_id = :shelfId")
    abstract suspend fun rowsOf(shelfId: Long): List<BookShelfEntity>
}

@Dao
abstract class FolderDao {
    @Upsert
    abstract suspend fun upsert(folders: List<FolderEntity>)

    /** The folders of a full scan in place of the last one's; chosen folders stay. */
    @Transaction
    open suspend fun replaceFound(folders: List<FolderEntity>) {
        clearFound()
        upsert(folders)
    }

    @Query("SELECT * FROM folder ORDER BY book_count DESC, label")
    abstract fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder WHERE chosen_by_user = 1")
    abstract suspend fun chosen(): List<FolderEntity>

    @Query("DELETE FROM folder WHERE chosen_by_user = 0")
    abstract suspend fun clearFound()

    @Query("DELETE FROM folder WHERE path = :path")
    abstract suspend fun delete(path: String)
}

@Dao
abstract class RecentSearchDao {
    @Query("SELECT * FROM recent_search ORDER BY used_at DESC LIMIT 10")
    abstract fun observe(): Flow<List<RecentSearchEntity>>

    @Upsert
    abstract suspend fun upsert(search: RecentSearchEntity)

    @Query("DELETE FROM recent_search WHERE text NOT IN (SELECT text FROM recent_search ORDER BY used_at DESC LIMIT 10)")
    abstract suspend fun trim()

    @Query("DELETE FROM recent_search")
    abstract suspend fun clear()

    /** Keeps [text] as the newest search, and only the last ten. */
    @Transaction
    open suspend fun add(text: String, now: Long) {
        upsert(RecentSearchEntity(text.trim(), now))
        trim()
    }
}
