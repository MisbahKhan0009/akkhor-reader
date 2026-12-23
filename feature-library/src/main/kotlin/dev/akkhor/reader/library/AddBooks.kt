package dev.akkhor.reader.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.akkhor.reader.data.scan.ChosenFolders
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The two ways books come in by hand: one file, or a folder. Each opens the system's picker. */
internal class BookPickers(val openFile: () -> Unit, val addFolder: () -> Unit)

/**
 * The system pickers of the Library (L01, L14, L07). [onBook] gets the row
 * of the picked file, new or back from a removal, or null when it could
 * not be added. A picked folder is scanned at once; [onFolder] says
 * whether that worked. Closing a picker calls nothing.
 */
@Composable
internal fun rememberBookPickers(onBook: suspend (Long?) -> Unit, onFolder: (Boolean) -> Unit): BookPickers {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book by rememberUpdatedState(onBook)
    val folder by rememberUpdatedState(onFolder)
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { book(orNull { ChosenFolders.addDocument(context, uri) }) }
    }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                val added = orNull { ChosenFolders.add(context, uri) } != null
                if (added) Scans.startAgain(context)
                folder(added)
            }
        }
    }
    return remember(file, tree) {
        BookPickers(
            // A phone without a picker app answers like a file that cannot be added.
            openFile = { runCatching { file.launch(BookTypes) }.onFailure { scope.launch { book(null) } } },
            addFolder = { runCatching { tree.launch(null) }.onFailure { folder(false) } },
        )
    }
}

/** Null when a provider refuses, instead of a crash. */
private suspend fun <T> orNull(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** What the system picker offers: the book types, and the general ones phones give to MOBI, FB2 and CBZ files. */
private val BookTypes = arrayOf(
    "application/pdf",
    "application/epub+zip",
    "text/plain",
    "application/x-mobipocket-ebook",
    "application/octet-stream",
    "application/zip",
    "application/x-fictionbook+xml",
    "application/vnd.comicbook+zip",
)

/** The "+" at the top right of the Library (L01, L14); its menu grows from it. */
@Composable
internal fun AddBooksButton(pickers: BookPickers, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        RoundButton(AkIcons.Plus, stringResource(R.string.add_books), { open = true }, ground = AkTheme.colors.glassSolid)
        if (open) {
            GrowingMenu(stringResource(R.string.add_books), onDismiss = { open = false }) { act ->
                MenuRow(stringResource(R.string.open_file), LibraryIcons.File) { act(pickers.openFile) }
                MenuRow(stringResource(R.string.add_folder), LibraryIcons.Folder) { act(pickers.addFolder) }
            }
        }
    }
}
