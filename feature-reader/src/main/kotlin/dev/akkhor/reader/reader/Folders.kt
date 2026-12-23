package dev.akkhor.reader.reader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import dev.akkhor.reader.data.db.BookEntity
import java.io.File

/** Opens the system Files app at the folder of [row]; false when no app can. */
internal fun showInFolder(context: Context, row: BookEntity): Boolean {
    val uri = folderUri(row) ?: return false
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(view)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private fun folderUri(row: BookEntity): Uri? {
    if (row.path.startsWith("content:")) {
        val tree = row.treeUri?.let(Uri::parse) ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    }
    val folder = File(row.path).parentFile?.path ?: return null
    @Suppress("DEPRECATION")
    val phone = Environment.getExternalStorageDirectory().path
    val id = when {
        folder == phone -> "primary:"
        folder.startsWith("$phone/") -> "primary:" + folder.removePrefix("$phone/")
        // A memory card: /storage/<volume>/<folder>.
        folder.startsWith("/storage/") -> folder.removePrefix("/storage/").let { it.substringBefore('/') + ":" + it.substringAfter('/', "") }
        else -> return null
    }
    return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", id)
}
