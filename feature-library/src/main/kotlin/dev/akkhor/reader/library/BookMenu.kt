package dev.akkhor.reader.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.pressScale

/** What the book menu can do (L04). */
internal enum class BookAction { SHARE, DETAILS, SELECT, TOGGLE_FINISHED, ADD_TO_SHELF, SHOW_IN_FOLDER, REMOVE, DELETE_FILE }

/**
 * Where the menu goes beside its card: above it when there is room (L04),
 * else below, else as near as the screen allows. [onOrigin] gets the
 * corner of the menu that touches the card, which it grows from.
 */
internal class BesideCard(
    private val gap: Int,
    /** Kept free at the sides and the bottom. */
    private val margin: Int,
    /** Kept free at the top, where the status bar is. */
    private val top: Int,
    private val onOrigin: (TransformOrigin) -> Unit = {},
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val left = anchorBounds.center.x <= windowSize.width / 2
        val x = (if (left) anchorBounds.left else anchorBounds.right - popupContentSize.width)
            .coerceIn(margin, maxOf(margin, windowSize.width - popupContentSize.width - margin))
        val above = anchorBounds.top - gap - popupContentSize.height
        val below = anchorBounds.bottom + gap
        val lowest = maxOf(top, windowSize.height - popupContentSize.height - margin)
        val (y, fromY) = when {
            above >= top -> above to 1f
            below <= lowest -> below to 0f
            else -> (anchorBounds.center.y - popupContentSize.height / 2).coerceIn(top, lowest) to 0.5f
        }
        onOrigin(TransformOrigin(if (left) 0f else 1f, fromY))
        return IntOffset(x, y)
    }
}

/**
 * A menu that grows from the corner nearest its control, on a solid
 * ground (a popup window has no backdrop to blur). [content] wraps each
 * action in the `act` it is given: it runs once, and the menu closes.
 */
@Composable
internal fun GrowingMenu(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.(act: (() -> Unit) -> Unit) -> Unit) {
    val density = LocalDensity.current
    val grow = rememberGrow()
    var origin by remember { mutableStateOf(TransformOrigin(0f, 1f)) }
    val place = remember(density) {
        with(density) { BesideCard(gap = 8.dp.roundToPx(), margin = 14.dp.roundToPx(), top = 40.dp.roundToPx()) { origin = it } }
    }
    val act: (() -> Unit) -> Unit = { action ->
        if (!grow.closing) {
            action()
            grow.close(onDismiss)
        }
    }
    Popup(popupPositionProvider = place, onDismissRequest = { grow.close(onDismiss) }, properties = PopupProperties(focusable = true)) {
        AnimatedVisibility(visibleState = grow.visible, enter = growIn(origin), exit = growOut(origin)) {
            Column(
                Modifier
                    .width(250.dp)
                    .sheetGround(RoundedCornerShape(26.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
                    .semantics { paneTitle = title },
            ) { content(act) }
        }
    }
}

/**
 * The book menu (L04), from the long-pressed card: a row of icons (Share,
 * Details, Select), then the other actions, and Delete file apart from
 * them.
 */
@Composable
internal fun BookMenu(book: BookEntity, onDismiss: () -> Unit, onAction: (BookAction) -> Unit) {
    val c = AkTheme.colors
    GrowingMenu(stringResource(R.string.book_menu), onDismiss) { run ->
        val act: (BookAction) -> Unit = { action -> run { onAction(action) } }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceAround) {
            val clear = Color.Transparent
            RoundButton(LibraryIcons.Share, stringResource(R.string.menu_share), { act(BookAction.SHARE) }, ground = clear)
            RoundButton(LibraryIcons.Info, stringResource(R.string.menu_details), { act(BookAction.DETAILS) }, ground = clear)
            RoundButton(LibraryIcons.Select, stringResource(R.string.menu_select), { act(BookAction.SELECT) }, ground = clear)
        }
        Hairline(Modifier.padding(end = 16.dp, top = 4.dp, bottom = 4.dp))
        val finished = book.status == BookStatus.FINISHED
        MenuRow(stringResource(if (finished) R.string.menu_mark_unread else R.string.menu_mark_finished), AkIcons.Check) { act(BookAction.TOGGLE_FINISHED) }
        MenuRow(stringResource(R.string.menu_add_to_shelf), AkIcons.Plus) { act(BookAction.ADD_TO_SHELF) }
        MenuRow(stringResource(R.string.menu_show_in_folder), LibraryIcons.ShowInFolder) { act(BookAction.SHOW_IN_FOLDER) }
        MenuRow(stringResource(R.string.menu_remove), LibraryIcons.Remove) { act(BookAction.REMOVE) }
        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(8.dp).background(c.fill3))
        MenuRow(stringResource(R.string.menu_delete_file), LibraryIcons.Delete, destructive = true) { act(BookAction.DELETE_FILE) }
    }
}

@Composable
internal fun MenuRow(text: String, icon: ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) AkTheme.colors.red else AkTheme.colors.t1
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressScale(interaction, 0.98f)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkText(text, AkTheme.type.body, Modifier.weight(1f), color = color)
        AkIcon(icon, color, Modifier.size(21.dp), size = 21.dp)
    }
}
