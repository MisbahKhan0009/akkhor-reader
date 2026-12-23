package dev.akkhor.reader.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.pressScale

/** A set of book ids across rotation, as plain numbers; null (not choosing) saves nothing. */
internal val IdSetSaver: Saver<MutableState<Set<Long>?>, LongArray> = Saver(
    save = { state -> state.value?.toLongArray() },
    restore = { ids -> mutableStateOf<Set<Long>?>(ids.toSet()) },
)

/** The header while choosing books (L05): done, "Select books", and all or none. */
@Composable
internal fun SelectionHeader(allChosen: Boolean, onDone: () -> Unit, onAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RoundButton(LibraryIcons.Close, stringResource(R.string.select_done), onDone)
        AkText(
            stringResource(R.string.select_title),
            AkTheme.type.headline.copy(textAlign = TextAlign.Center),
            Modifier.weight(1f).semantics { heading() },
            maxLines = 1,
        )
        TextAction(stringResource(if (allChosen) R.string.select_none else R.string.select_all), onAll)
    }
}

/** A short action in the accent ink, 44 dp high. */
@Composable
internal fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 48.dp)
            .pressScale(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        AkText(text, AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = AkTheme.colors.accentInk, maxLines = 1)
    }
}

/**
 * The multi-select bar (L05) in place of the tab bar: how many are
 * chosen, then Share, Add to shelf, Mark finished and Remove.
 */
@Composable
internal fun BoxScope.SelectionBar(
    count: Int,
    language: String,
    onShare: () -> Unit,
    onShelf: () -> Unit,
    onFinished: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(31.dp)
    val number = LibraryLogic.digits(count.toString(), language)
    val any = count > 0
    val clear = Color.Transparent
    Row(
        Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 62.dp)
            .clip(shape)
            .background(c.glassSolid, shape)
            .blockTouches()
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AkText(
            stringResource(R.string.selected_count, number),
            AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            maxLines = 2,
        )
        RoundButton(LibraryIcons.Share, pluralStringResource(R.plurals.select_share, count, number), onShare, ground = clear, enabled = any)
        RoundButton(AkIcons.Plus, pluralStringResource(R.plurals.select_shelf, count, number), onShelf, ground = clear, enabled = any)
        RoundButton(AkIcons.Check, pluralStringResource(R.plurals.select_finished, count, number), onFinished, ground = clear, enabled = any)
        RoundButton(LibraryIcons.Remove, pluralStringResource(R.plurals.select_remove, count, number), onRemove, ground = clear, enabled = any)
    }
}

/** A short message over the bottom of the Library, with Undo when there is something to undo. */
internal class Toast(val message: String, val undo: (suspend () -> Unit)? = null) {
    /** F05: 4 seconds, or 8 with Undo. */
    val millis: Long get() = if (undo == null) 4000 else 8000
}

@Composable
internal fun BoxScope.ToastBar(toast: Toast, bottom: Dp, onUndo: () -> Unit) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(26.dp)
    Row(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottom, start = 16.dp, end = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(c.glassSolid, shape)
            .blockTouches()
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AkText(toast.message, AkTheme.type.subhead, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 3)
        if (toast.undo != null) TextAction(stringResource(R.string.undo), onUndo)
    }
}
