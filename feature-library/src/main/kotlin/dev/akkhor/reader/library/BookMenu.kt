package dev.akkhor.reader.library

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.pressScale
import java.util.Date

/** What the book menu can do (L04, part of it in A2). */
internal enum class BookAction { DETAILS, SELECT, ADD_TO_SHELF, TOGGLE_FINISHED, REMOVE, DELETE_FILE }

/**
 * The book menu (L04): grows over the long-pressed card, on the
 * text-carrying glass tint (opaque here: a popup window has no backdrop
 * to blur). Details, Add to shelf, Mark finished or unread, Remove from
 * library.
 */
@Composable
internal fun BookMenu(book: BookEntity, onDismiss: () -> Unit, onAction: (BookAction) -> Unit) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val title = stringResource(R.string.book_menu)
    Popup(alignment = Alignment.Center, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier
                .widthIn(min = 220.dp, max = 280.dp)
                .clip(shape)
                .background(c.glassSolid, shape)
                .semantics { paneTitle = title },
        ) {
            MenuRow(stringResource(R.string.menu_details)) { onAction(BookAction.DETAILS) }
            Hairline()
            MenuRow(stringResource(R.string.menu_select)) { onAction(BookAction.SELECT) }
            Hairline()
            MenuRow(stringResource(R.string.menu_add_to_shelf)) { onAction(BookAction.ADD_TO_SHELF) }
            Hairline()
            MenuRow(
                stringResource(if (book.status == BookStatus.FINISHED) R.string.menu_mark_unread else R.string.menu_mark_finished),
            ) { onAction(BookAction.TOGGLE_FINISHED) }
            Hairline()
            MenuRow(stringResource(R.string.menu_remove)) { onAction(BookAction.REMOVE) }
            Hairline()
            MenuRow(stringResource(R.string.menu_delete_file), destructive = true) { onAction(BookAction.DELETE_FILE) }
        }
    }
}

@Composable
private fun MenuRow(text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressScale(interaction, 0.98f)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        AkText(text, AkTheme.type.body, color = if (destructive) AkTheme.colors.red else AkTheme.colors.t1)
    }
}

/** A short message with Undo over the bottom of the Library; it goes after a few seconds. */
internal data class UndoToast(val message: String, val undo: suspend () -> Unit, val id: Long = System.nanoTime())

@Composable
internal fun BoxScope.ToastBar(toast: UndoToast, bottom: androidx.compose.ui.unit.Dp, onUndo: () -> Unit) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(24.dp)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottom, start = 16.dp, end = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(c.glassSolid, shape)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AkText(toast.message, AkTheme.type.subhead, Modifier.weight(1f), maxLines = 2)
        Box(
            Modifier
                .heightIn(min = 48.dp)
                .pressScale(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onUndo)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            AkText(stringResource(R.string.undo), AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.accentInk)
        }
    }
}

/**
 * Book details (L06): cover, title, authors, format, size, pages, folder,
 * added and last read, on a sheet over a scrim. Digits follow [language].
 */
@Composable
internal fun BoxScope.BookDetails(book: BookEntity, language: String, onClose: () -> Unit) {
    val c = AkTheme.colors
    val context = LocalContext.current
    val cover by rememberCover(book.coverFile)
    val dateFormat = remember(context) { DateFormat.getMediumDateFormat(context) }
    fun date(ms: Long?): String? = ms?.let { LibraryLogic.digits(dateFormat.format(Date(it)), language) }
    val rows = listOfNotNull(
        stringResource(R.string.details_format) to book.format.uppercase(),
        stringResource(R.string.details_size) to LibraryLogic.digits(Formatter.formatShortFileSize(context, book.size), language),
        book.pages?.let { stringResource(R.string.details_pages) to LibraryLogic.digits(it.toString(), language) },
        stringResource(R.string.details_folder) to book.folder,
        stringResource(R.string.details_added) to (date(book.addedAt) ?: ""),
        stringResource(R.string.details_last_read) to (date(book.openedAt) ?: stringResource(R.string.details_never)),
    )
    val scrimInteraction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(c.scrim)
            .clickable(scrimInteraction, indication = null, onClick = onClose),
    )
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .clip(shape)
            .background(c.glassSolid, shape)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .width(88.dp)
                    .height(132.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(androidx.compose.ui.graphics.Color(book.coverTint ?: dev.akkhor.reader.data.covers.CoverTint.fromTitle(book.displayTitle))),
            ) {
                cover?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Column(Modifier.weight(1f)) {
                AkText(book.displayTitle, AkTheme.type.title3, Modifier.semantics { heading() }, maxLines = 4)
                if (book.authorList.isNotEmpty()) {
                    AkText(book.authorList.joinToString(", "), AkTheme.type.subhead, Modifier.padding(top = 4.dp), color = c.t2, maxLines = 3)
                }
            }
        }
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, (label, value) ->
                if (i > 0) Hairline()
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AkText(label, AkTheme.type.body, Modifier.weight(1f), color = c.t2)
                    AkText(value, AkTheme.type.body, Modifier.padding(start = 12.dp), maxLines = 2)
                }
            }
        }
        AkButton(stringResource(R.string.close), onClose, Modifier.fillMaxWidth(), primary = false)
    }
}

/**
 * Sends the book's file to another app (X01, X03): a content URI as it
 * is, a file through this app's FileProvider. False when no app takes it.
 */
internal fun openElsewhere(context: android.content.Context, book: BookEntity): Boolean {
    val uri = if (book.path.startsWith("content:")) {
        android.net.Uri.parse(book.path)
    } else {
        runCatching {
            androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", java.io.File(book.path))
        }.getOrNull() ?: return false
    }
    val ext = book.name.substringAfterLast('.', "").lowercase()
    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
        .setDataAndType(uri, mime)
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching {
        context.startActivity(android.content.Intent.createChooser(intent, null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

/**
 * X01 (copy-protected) and X03 (not supported yet): grows over the
 * Library from the tapped card. Title and author come from peek. Open in
 * another app, Keep in library (or close), Remove from library.
 */
@Composable
internal fun BoxScope.BlockedBookSheet(
    book: BookEntity,
    language: String,
    onClose: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = AkTheme.colors
    val context = LocalContext.current
    val scrimInteraction = remember { MutableInteractionSource() }
    var failed by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(c.scrim)
            .clickable(scrimInteraction, indication = null, onClick = onClose),
    )
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .clip(shape)
            .background(c.glassSolid, shape)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val heading = stringResource(if (book.isProtected) R.string.x01_title else R.string.x03_title)
        AkText(heading, AkTheme.type.title3, Modifier.semantics { heading() })
        AkText(book.displayTitle, AkTheme.type.headline, maxLines = 3)
        book.authorList.firstOrNull()?.let { AkText(it, AkTheme.type.subhead, color = c.t2, maxLines = 2) }
        AkText(
            LibraryLogic.digits(
                "${book.format.uppercase()} · ${Formatter.formatShortFileSize(context, book.size)} · ${book.folder}",
                language,
            ),
            AkTheme.type.footnote,
            color = c.t2,
            maxLines = 2,
        )
        AkText(
            if (book.isProtected) {
                stringResource(R.string.x01_body, book.displayTitle)
            } else {
                stringResource(R.string.x03_body, book.name.substringAfterLast('.', book.format).uppercase())
            },
            AkTheme.type.body,
            color = c.t1,
        )
        if (failed) AkText(stringResource(R.string.no_other_app), AkTheme.type.subhead, color = c.red)
        AkButton(stringResource(R.string.open_other_app), { failed = !openElsewhere(context, book) }, Modifier.fillMaxWidth())
        AkButton(stringResource(R.string.keep_in_library), onClose, Modifier.fillMaxWidth(), primary = false)
        AkButton(stringResource(R.string.menu_remove), onRemove, Modifier.fillMaxWidth(), primary = false)
        AkText(stringResource(R.string.remove_note), AkTheme.type.footnote, color = c.t2)
    }
}

/**
 * The multi-select bar (L05) in place of the tab bar: how many are
 * chosen, Done, and Add to shelf, Mark finished, Remove (with Undo).
 */
@Composable
internal fun BoxScope.SelectionBar(
    count: Int,
    language: String,
    onDone: () -> Unit,
    onShelf: () -> Unit,
    onFinished: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(c.glassSolid, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AkText(
                LibraryLogic.digits(stringResource(R.string.selected_count, count.toString()), language),
                AkTheme.type.headline,
                Modifier.weight(1f).padding(start = 4.dp),
            )
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .pressScale(interaction)
                    .clickable(interaction, indication = null, role = Role.Button, onClick = onDone)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                AkText(stringResource(R.string.done), AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.accentInk)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            dev.akkhor.reader.design.AkChip(stringResource(R.string.menu_add_to_shelf), false, onShelf, Modifier.weight(1f))
            dev.akkhor.reader.design.AkChip(stringResource(R.string.action_finished), false, onFinished, Modifier.weight(1f))
            dev.akkhor.reader.design.AkChip(stringResource(R.string.action_remove), false, onRemove, Modifier.weight(1f))
        }
    }
}

/**
 * Deletes the book's file (L12, the only way a file is deleted): a file
 * path directly, a document through its provider. True when it is gone.
 */
internal fun deleteBookFile(context: android.content.Context, book: BookEntity): Boolean =
    runCatching {
        if (book.path.startsWith("content:")) {
            android.provider.DocumentsContract.deleteDocument(context.contentResolver, android.net.Uri.parse(book.path))
        } else {
            val f = java.io.File(book.path)
            f.delete() || !f.exists()
        }
    }.getOrDefault(false)

/**
 * The delete confirmation (L12): names the file and its folder and says
 * what goes with it. Cancel comes first, so it has the focus first.
 */
@Composable
internal fun BoxScope.DeleteConfirm(book: BookEntity, failed: Boolean, onCancel: () -> Unit, onDelete: () -> Unit) {
    val c = AkTheme.colors
    val scrimInteraction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(c.scrim)
            .clickable(scrimInteraction, indication = null, onClick = onCancel),
    )
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .align(Alignment.Center)
            .padding(24.dp)
            .widthIn(max = 360.dp)
            .clip(shape)
            .background(c.glassSolid, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkText(stringResource(R.string.delete_title), AkTheme.type.title3, Modifier.semantics { heading() })
        AkText(stringResource(R.string.delete_body, book.name, book.folder), AkTheme.type.body, color = c.t2)
        if (failed) AkText(stringResource(R.string.delete_failed), AkTheme.type.subhead, color = c.red)
        AkButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth(), primary = false)
        AkButton(stringResource(R.string.delete), onDelete, Modifier.fillMaxWidth())
    }
}
