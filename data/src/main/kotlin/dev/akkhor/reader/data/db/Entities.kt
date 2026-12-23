package dev.akkhor.reader.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** How far a book is: new (never opened), reading, finished. */
object BookStatus {
    const val NEW = "new"
    const val READING = "reading"
    const val FINISHED = "finished"
}

/**
 * One book file the library knows. [path] is a file path for books found
 * with All files access, or a document URI for books in chosen folders
 * ([treeUri] then names the chosen folder). A book that was not seen at
 * the end of a full scan is [missing], never deleted. A book the user
 * removed from the library is [removed]; the file stays.
 */
@Entity(
    tableName = "book",
    indices = [
        Index(value = ["path"], unique = true),
        Index(value = ["fingerprint"]),
        Index(value = ["folder"]),
    ],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    @ColumnInfo(name = "tree_uri") val treeUri: String? = null,
    /** The file name, with its extension. */
    val name: String,
    /** The folder shown to people ("Download", "Books/Bangla"). */
    val folder: String,
    /** The engine's format id ("pdf", "epub", ...), or the extension for files it does not read ("kfx", "cbr"). */
    val format: String,
    val size: Long,
    val mtime: Long,
    val fingerprint: String? = null,
    val supported: Boolean = true,
    @ColumnInfo(name = "protected") val isProtected: Boolean = false,
    @ColumnInfo(name = "password_needed") val passwordNeeded: Boolean = false,
    val title: String? = null,
    /** Authors joined with "\n". */
    val authors: String? = null,
    val language: String? = null,
    @ColumnInfo(name = "has_cover") val hasCover: Boolean = false,
    /** The rendered cover's file name under files/covers, once made. */
    @ColumnInfo(name = "cover_file") val coverFile: String? = null,
    /** ARGB tint for text over the cover; null until the cover is made. */
    @ColumnInfo(name = "cover_tint") val coverTint: Int? = null,
    val pages: Int? = null,
    @ColumnInfo(name = "length_chars") val lengthChars: Int? = null,
    val locator: String? = null,
    /** 0 to 1. */
    val progress: Double = 0.0,
    val status: String = BookStatus.NEW,
    @ColumnInfo(name = "added_at") val addedAt: Long,
    @ColumnInfo(name = "opened_at") val openedAt: Long? = null,
    @ColumnInfo(name = "finished_at") val finishedAt: Long? = null,
    val missing: Boolean = false,
    /** Removed from the library by the user (L04): the scanner leaves it out until it is added again. */
    val removed: Boolean = false,
    /** The reader's look for this book (JSON, written by :feature-reader); null follows the default. */
    val appearance: String? = null,
    /** The layout [screenCounts] was counted for. */
    @ColumnInfo(name = "layout_key") val layoutKey: String? = null,
    /** Screens per reading unit (JSON), so page numbers show at once next time. */
    @ColumnInfo(name = "screen_counts") val screenCounts: String? = null,
) {
    /** The title to show: the book's own, else the file name without its extension. */
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.', name)

    val authorList: List<String>
        get() = authors?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()
}

/**
 * What a scan writes to a book it already knows: only the columns that
 * describe the file. The place in the book, the status, the shelves and
 * [BookEntity.removed] belong to the user, so nothing done while a scan
 * runs is undone by it.
 */
data class BookFileUpdate(
    val id: Long,
    val path: String,
    @ColumnInfo(name = "tree_uri") val treeUri: String?,
    val name: String,
    val folder: String,
    val format: String,
    val size: Long,
    val mtime: Long,
    val fingerprint: String?,
    val supported: Boolean,
    @ColumnInfo(name = "protected") val isProtected: Boolean,
    @ColumnInfo(name = "password_needed") val passwordNeeded: Boolean,
    val title: String?,
    val authors: String?,
    val language: String?,
    @ColumnInfo(name = "has_cover") val hasCover: Boolean,
    val missing: Boolean = false,
)

/** What marking a book finished or unread changes, for its Undo. */
data class BookStatusUpdate(
    val id: Long,
    val status: String,
    val progress: Double,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
)

/**
 * A PDF password the user asked to remember (X10), encrypted with a key
 * that never leaves the Android Keystore. Kept by the file's content, so
 * it survives a move.
 */
@Entity(tableName = "password")
class PasswordEntity(
    @PrimaryKey val fingerprint: String,
    val iv: ByteArray,
    val data: ByteArray,
)

/** Automatic shelves; custom shelves have none. */
object AutoShelf {
    const val RECENT = "recent"
    const val UNFINISHED = "unfinished"
    const val FINISHED = "finished"

    /** One automatic shelf per format: "format:pdf". */
    fun format(id: String) = "format:$id"
}

@Entity(tableName = "shelf")
data class ShelfEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    /** Null for a custom shelf; one of [AutoShelf] for an automatic one. */
    val auto: String? = null,
    /** Automatic shelves can be switched off in L10. */
    val enabled: Boolean = true,
)

@Entity(
    tableName = "book_shelf",
    primaryKeys = ["book_id", "shelf_id"],
    foreignKeys = [
        ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["book_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ShelfEntity::class, parentColumns = ["id"], childColumns = ["shelf_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["shelf_id"])],
)
data class BookShelfEntity(
    @ColumnInfo(name = "book_id") val bookId: Long,
    @ColumnInfo(name = "shelf_id") val shelfId: Long,
)

/** A folder that holds books, or a folder the user chose (SAF tree). */
@Entity(tableName = "folder")
data class FolderEntity(
    /** A file path, or a tree URI for a chosen folder. */
    @PrimaryKey val path: String,
    /** What to show: the folder's name or its path under the storage root. */
    val label: String,
    @ColumnInfo(name = "chosen_by_user") val chosenByUser: Boolean = false,
    @ColumnInfo(name = "book_count") val bookCount: Int = 0,
    @ColumnInfo(name = "last_scan") val lastScan: Long? = null,
)

/** A title search typed in L08; the last ten are kept. */
@Entity(tableName = "recent_search")
data class RecentSearchEntity(
    @PrimaryKey val text: String,
    @ColumnInfo(name = "used_at") val usedAt: Long,
)

/** A shelf with how many books it holds, for chips and L10. */
data class ShelfCount(
    val id: Long,
    val name: String,
    val position: Int,
    val auto: String?,
    val enabled: Boolean,
    val count: Int,
)
