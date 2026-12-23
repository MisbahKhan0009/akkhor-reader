package dev.akkhor.reader.library

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import dev.akkhor.reader.data.covers.Covers
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

/** The rules for book files that need no Android, so JVM tests cover them. */
internal object FileRules {
    /** A share goes out as one message between apps, which has a size limit: this many books at most. */
    const val MAX_SHARE = 100

    /** The type other apps know [name] by, from its extension; Android's own table misses most book formats. */
    fun mime(name: String): String {
        val n = name.lowercase()
        return when {
            n.endsWith(".fb2.zip") -> "application/zip"
            else -> when (n.substringAfterLast('.', "")) {
                "pdf" -> "application/pdf"
                "epub" -> "application/epub+zip"
                "txt" -> "text/plain"
                "mobi" -> "application/x-mobipocket-ebook"
                "azw", "azw3", "kfx" -> "application/vnd.amazon.ebook"
                "fb2" -> "application/x-fictionbook+xml"
                "cbz" -> "application/vnd.comicbook+zip"
                "cbr" -> "application/vnd.comicbook-rar"
                "cb7" -> "application/x-cb7"
                else -> "application/octet-stream"
            }
        }
    }

    /** One type for several files: theirs when it is the same, else the common first part, else anything. */
    fun commonType(types: Collection<String>): String {
        val all = types.toSet()
        if (all.size == 1) return all.first()
        val first = all.map { it.substringBefore('/') }.toSet()
        return if (first.size == 1) "${first.first()}/*" else "*/*"
    }

    /**
     * The system Files app's name for the folder of the file at [path]
     * ("primary:Books/Bangla"); null when it is not on shared storage.
     */
    fun folderDocument(path: String): String? {
        val folder = path.substringBeforeLast('/', "")
        val m = Regex("^/storage/(emulated/\\d+|[^/]+)(?:/(.*))?$").find(folder) ?: return null
        val (volume, rest) = m.destructured
        if (volume == "self" || volume == "emulated") return null
        return (if (volume.startsWith("emulated/")) "primary" else volume) + ":" + rest
    }

    /** The folder document of a file document in the Files app's own storage ("primary:Books/a.pdf"); null for other ids. */
    fun parentDocument(id: String): String? {
        if (':' !in id) return null
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':')
        return if ('/' in path) "$volume:${path.substringBeforeLast('/')}" else "$volume:"
    }

    /** A file's size and date, as the scanner stores them (0 when its provider gives none). */
    data class Stamp(val size: Long, val mtime: Long)

    /**
     * Whether the file may be deleted (L12): the row must still be the
     * book the person was [asked] about, and the file [onDisk] must still
     * be the one the row describes.
     */
    fun checkDelete(asked: BookEntity, row: BookEntity?, onDisk: Stamp?): DeleteResult = when {
        row == null || row.path != asked.path || row.size != asked.size || row.mtime != asked.mtime -> DeleteResult.CHANGED
        onDisk == null -> DeleteResult.NOT_THERE
        onDisk.size != row.size || onDisk.mtime != row.mtime -> DeleteResult.CHANGED
        else -> DeleteResult.DELETED
    }
}

/** How a delete ended (L12). */
internal enum class DeleteResult { DELETED, CHANGED, NOT_THERE, FAILED }

private const val FILES_AUTHORITY = "com.android.externalstorage.documents"

/** The book's file for another app: a content URI as it is, a file through this app's FileProvider. Reads the disk. */
private fun shareUri(context: Context, book: BookEntity): Uri? {
    if (book.path.startsWith("content:")) return Uri.parse(book.path)
    val file = File(book.path)
    if (!file.isFile) return null
    return runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", file) }.getOrNull()
}

/**
 * Opens Android's share menu with the books' real files (L04, L05),
 * never a link. Books whose file is gone are left out; false when none is
 * left or no app takes them.
 */
internal suspend fun shareBooks(context: Context, books: List<BookEntity>): Boolean {
    val uris = withContext(Dispatchers.IO) { books.mapNotNull { b -> shareUri(context, b)?.let { b to it } } }
    if (uris.isEmpty()) return false
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_STREAM, uris.first().second)
            .putExtra(Intent.EXTRA_SUBJECT, uris.first().first.displayTitle)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris.map { it.second }))
    }
    // The read grant follows the clip: extras alone carry it only for some apps.
    val clip = ClipData.newRawUri(null, uris.first().second)
    uris.drop(1).forEach { clip.addItem(ClipData.Item(it.second)) }
    send.setType(FileRules.commonType(uris.map { FileRules.mime(it.first.name) }))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .clipData = clip
    return start(context, Intent.createChooser(send, null))
}

/** Opens the book in another app (X01, X03). False when no app takes it. */
internal suspend fun openElsewhere(context: Context, book: BookEntity): Boolean {
    val uri = withContext(Dispatchers.IO) { shareUri(context, book) } ?: return false
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, FileRules.mime(book.name))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return start(context, Intent.createChooser(view, null))
}

/** Opens the system Files app at the book's folder (L04). False when it cannot show it. */
internal fun showInFolder(context: Context, book: BookEntity): Boolean {
    val folder: Uri? = if (book.path.startsWith("content:")) {
        val uri = Uri.parse(book.path)
        val authority = uri.authority
        val parent = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()?.let { FileRules.parentDocument(it) }
        when {
            authority == null -> null
            authority == FILES_AUTHORITY && parent != null -> DocumentsContract.buildDocumentUri(authority, parent)
            // Another provider's ids say nothing about folders: its chosen folder is the nearest one known.
            else -> book.treeUri?.let { runCatching { DocumentsContract.buildDocumentUri(authority, DocumentsContract.getTreeDocumentId(Uri.parse(it))) }.getOrNull() }
        }
    } else {
        FileRules.folderDocument(book.path)?.let { DocumentsContract.buildDocumentUri(FILES_AUTHORITY, it) }
    }
    if (folder == null) return false
    return start(context, Intent(Intent.ACTION_VIEW).setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR))
}

private fun start(context: Context, intent: Intent): Boolean =
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/** The size and date of the book's file now; null when it is not there. */
private fun stampOf(context: Context, book: BookEntity): FileRules.Stamp? {
    if (!book.path.startsWith("content:")) {
        val f = File(book.path)
        return if (f.isFile) FileRules.Stamp(f.length(), f.lastModified()) else null
    }
    val columns = arrayOf(DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
    return runCatching {
        context.contentResolver.query(Uri.parse(book.path), columns, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            FileRules.Stamp(if (c.isNull(0)) 0L else c.getLong(0), if (c.isNull(1)) 0L else c.getLong(1))
        }
    }.getOrNull()
}

/**
 * Deletes the file of the book the person was [asked] about (L12, the
 * only way a file is deleted). The row is read again first, and a file
 * that is not the one the library knows is left alone. The cover goes
 * only when no other copy of the book uses it. Off the main thread, and
 * once the file is gone its row goes too, whatever happens to the screen.
 */
internal suspend fun deleteBook(context: Context, asked: BookEntity): DeleteResult = withContext(Dispatchers.IO + NonCancellable) {
    val books = AkkhorDatabase.get(context).books()
    val row = books.get(asked.id)
    val check = FileRules.checkDelete(asked, row, row?.let { stampOf(context, it) })
    if (check != DeleteResult.DELETED || row == null) return@withContext check
    val gone = runCatching {
        if (row.path.startsWith("content:")) {
            DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(row.path))
        } else {
            File(row.path).delete()
        }
    }.getOrDefault(false)
    if (!gone) return@withContext DeleteResult.FAILED
    books.delete(listOf(row.id))
    row.coverFile?.takeIf { it.isNotEmpty() }?.let { name ->
        if (books.coverUsers(name) == 0) Covers.file(context, name).delete()
    }
    DeleteResult.DELETED
}
