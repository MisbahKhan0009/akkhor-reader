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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.Hairline
import kotlinx.coroutines.launch
import java.util.Date

/** The dimmed library behind a sheet; a tap on it closes the sheet. TalkBack uses the sheet's own button. */
@Composable
internal fun Scrim(onClose: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(AkTheme.colors.scrim)
            .clickable(interaction, indication = null, onClick = onClose)
            .clearAndSetSemantics { },
    )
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
    Scrim(onClose)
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
                    .background(tintOf(book)),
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
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    Scrim(onClose)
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
        // Only the size takes the language's digits: "AZW3" and a folder
        // called "Comics 2024" are names.
        val size = LibraryLogic.digits(Formatter.formatShortFileSize(context, book.size), language)
        AkText(
            "${book.format.uppercase()} · $size · ${book.folder}",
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
        AkButton(stringResource(R.string.open_other_app), { scope.launch { failed = !openElsewhere(context, book) } }, Modifier.fillMaxWidth())
        AkButton(stringResource(R.string.keep_in_library), onClose, Modifier.fillMaxWidth(), primary = false)
        AkButton(stringResource(R.string.menu_remove), onRemove, Modifier.fillMaxWidth(), primary = false)
        AkText(stringResource(R.string.remove_note), AkTheme.type.footnote, color = c.t2)
    }
}

/**
 * The delete confirmation (L12): names the file and its folder and says
 * what goes with it. Cancel comes first, so it has the focus first. While
 * the delete runs ([busy]) nothing can be tapped. [result] is why the
 * last try deleted nothing; a file that changed cannot be tried again
 * from here, as this dialog describes the old one.
 */
@Composable
internal fun BoxScope.DeleteConfirm(
    book: BookEntity,
    busy: Boolean,
    result: DeleteResult?,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = AkTheme.colors
    Scrim { if (!busy) onCancel() }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .align(Alignment.Center)
            .padding(24.dp)
            .widthIn(max = 360.dp)
            .clip(shape)
            .background(c.glassSolid, shape)
            .blockTouches()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkText(stringResource(R.string.delete_title), AkTheme.type.title3, Modifier.semantics { heading() })
        AkText(stringResource(R.string.delete_body, book.name, book.folder), AkTheme.type.body, color = c.t2)
        val problem = when (result) {
            DeleteResult.CHANGED -> R.string.delete_changed
            DeleteResult.NOT_THERE -> R.string.delete_not_there
            DeleteResult.FAILED -> R.string.delete_failed
            DeleteResult.DELETED, null -> null
        }
        if (problem != null) {
            AkText(stringResource(problem), AkTheme.type.subhead, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.red)
        }
        AkButton(stringResource(R.string.cancel), onCancel, Modifier.fillMaxWidth(), primary = false, enabled = !busy)
        AkButton(
            stringResource(if (busy) R.string.deleting else R.string.delete),
            onDelete,
            Modifier.fillMaxWidth(),
            enabled = !busy && (result == null || result == DeleteResult.FAILED),
        )
    }
}
