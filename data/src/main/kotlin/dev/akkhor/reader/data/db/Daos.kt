package dev.akkhor.reader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** What the scanner needs to skip an unchanged file or relink a moved one. */
data class ScanRow(
    val id: Long,
    val path: String,
    val size: Long,
    val mtime: Long,
    val fingerprint: String?,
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

    @Query("SELECT id, path, size, mtime, fingerprint, missing, removed FROM book")
    abstract suspend fun scanRows(): List<ScanRow>

    /** A missing book with this content: the file moved (X04, relinked without asking). */
    @Query("SELECT * FROM book WHERE missing = 1 AND fingerprint = :fingerprint AND size = :size LIMIT 1")
    abstract suspend fun missingTwin(fingerprint: String, size: Long): BookEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(books: List<BookEntity>): List<Long>

    @Update
    abstract suspend fun update(books: List<BookEntity>)

    /** One batch of the scanner in one transaction: cards appear while the scan runs. */
    @Transaction
    open suspend fun writeBatch(inserts: List<BookEntity>, updates: List<BookEntity>) {
        if (inserts.isNotEmpty()) insert(inserts)
        if (updates.isNotEmpty()) update(updates)
    }

    @Query("UPDATE book SET missing = 1 WHERE id IN (:ids)")
    abstract suspend fun markMissing(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM book WHERE missing = 0 AND removed = 0")
    abstract fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM book WHERE missing = 0 AND removed = 0")
    abstract suspend fun count(): Int

    /** Books that can show a cover and have none made yet. */
    @Query("SELECT * FROM book WHERE missing = 0 AND removed = 0 AND cover_file IS NULL ORDER BY opened_at DESC, added_at DESC")
    abstract suspend fun needingCovers(): List<BookEntity>

    @Query("UPDATE book SET cover_file = :file, cover_tint = :tint WHERE id = :id")
    abstract suspend fun setCover(id: Long, file: String, tint: Int?)

    @Query("UPDATE book SET pages = :pages, length_chars = :length WHERE id = :id")
    abstract suspend fun setLength(id: Long, pages: Int?, length: Int?)

    /** Mark finished or unread (L04, L05). */
    @Query("UPDATE book SET status = :status, finished_at = :finishedAt, progress = CASE WHEN :status = 'new' THEN 0 ELSE progress END WHERE id IN (:ids)")
    abstract suspend fun setStatus(ids: List<Long>, status: String, finishedAt: Long?)

    @Query("UPDATE book SET removed = :removed WHERE id IN (:ids)")
    abstract suspend fun setRemoved(ids: List<Long>, removed: Boolean)

    @Query("SELECT * FROM book WHERE id IN (:ids)")
    abstract suspend fun getAll(ids: List<Long>): List<BookEntity>

    /** Puts rows back as they were: the Undo of a status change. */
    @Transaction
    open suspend fun restore(rows: List<BookEntity>) = update(rows)

    @Query("DELETE FROM book WHERE id IN (:ids)")
    abstract suspend fun delete(ids: List<Long>)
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
    abstract suspend fun membership(bookIds: List<Long>): List<BookShelfEntity>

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
    abstract suspend fun unlink(shelfId: Long, bookIds: List<Long>)

    @Query("DELETE FROM book_shelf WHERE book_id IN (:bookIds)")
    abstract suspend fun unlinkAll(bookIds: List<Long>)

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
        remove.forEach { unlink(it, bookIds) }
        return before
    }

    /** Undo of [applyShelves]: the books' membership as it was. */
    @Transaction
    open suspend fun restoreMembership(bookIds: List<Long>, before: List<BookShelfEntity>) {
        unlinkAll(bookIds)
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
interface FolderDao {
    @Upsert
    suspend fun upsert(folders: List<FolderEntity>)

    @Query("SELECT * FROM folder ORDER BY book_count DESC, label")
    fun observeAll(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder WHERE chosen_by_user = 1")
    suspend fun chosen(): List<FolderEntity>

    @Query("DELETE FROM folder WHERE chosen_by_user = 0")
    suspend fun clearFound()

    @Query("DELETE FROM folder WHERE path = :path")
    suspend fun delete(path: String)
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
