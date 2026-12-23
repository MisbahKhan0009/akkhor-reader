package dev.akkhor.reader.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.scan.ChosenFolders
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.BodyText
import dev.akkhor.reader.design.TopLevelScreen
import kotlinx.coroutines.launch

/**
 * L07: nothing found. Says what was searched and which formats count;
 * Scan again, Choose folders, and Open a file from Files.
 */
@Composable
internal fun LibraryEmpty(
    title: String,
    contentPadding: PaddingValues,
    settings: AppSettings,
    scan: ScanState,
    onOpenBook: (BookEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                ChosenFolders.add(context, uri)
                Scans.start(context)
            }
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val id = ChosenFolders.addDocument(context, uri) ?: return@launch
                AkkhorDatabase.get(context).books().get(id)?.let(onOpenBook)
            }
        }
    }
    TopLevelScreen(title, contentPadding) {
        if (scan.running) {
            BodyText(stringResource(R.string.scanning_now))
            return@TopLevelScreen
        }
        AkText(
            stringResource(R.string.empty_title),
            AkTheme.type.title2,
            Modifier.padding(horizontal = 20.dp).semantics { heading() },
        )
        Spacer(Modifier.height(8.dp))
        BodyText(
            stringResource(if (settings.scope == ScanScope.DEVICE) R.string.empty_where_device else R.string.empty_where_folders),
        )
        Spacer(Modifier.height(8.dp))
        BodyText(stringResource(R.string.empty_formats))
        Spacer(Modifier.height(24.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AkButton(stringResource(R.string.scan_again), { Scans.start(context) }, Modifier.fillMaxWidth())
            AkButton(stringResource(R.string.choose_folders), { tree.launch(null) }, Modifier.fillMaxWidth(), primary = false)
            AkButton(
                stringResource(R.string.open_file),
                { file.launch(BookTypes) },
                Modifier.fillMaxWidth(),
                primary = false,
            )
        }
    }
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

/** Archive (A01). A1 placeholder. */
@Composable
fun ArchiveScreen(title: String, contentPadding: PaddingValues) {
    TopLevelScreen(title, contentPadding) {
        BodyText(stringResource(R.string.archive_placeholder))
    }
}
