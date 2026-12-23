package dev.akkhor.reader.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.covers.CoverTint
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.design.pressScale

/** The check on a book while choosing several (L05). */
@Composable
private fun SelectedMark(on: Boolean, modifier: Modifier = Modifier) {
    val c = AkTheme.colors
    Box(
        modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (on) c.accent else Color.Black.copy(alpha = 0.32f))
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) AkIcon(AkIcons.Check, c.onAccent, size = 18.dp)
    }
}

/** The tint behind a card's text: the cover's own, else one from the title. */
internal fun tintOf(book: BookEntity): Color =
    Color(book.coverTint ?: CoverTint.fromTitle(book.displayTitle))

/**
 * One cover card (L01): the cover fills the 2:3 card, and the "melt" at
 * the bottom carries the title, the author and the one meta label in
 * white on the cover's tint. Without a cover the card is the tint with
 * the title in the book's script; before the cover exists, a still
 * skeleton (X07).
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun BookCard(
    book: BookEntity,
    words: LibraryLogic.LabelWords,
    language: String,
    chosen: Boolean? = null,
    lifted: Boolean = false,
    onLongPress: () -> Unit = {},
    onOpen: () -> Unit,
) {
    val lift by animateFloatAsState(
        targetValue = if (lifted) 1.03f else 1f,
        animationSpec = if (LocalReduceMotion.current) snap() else AkSprings.Lens.spec(),
        label = "lift",
    )
    val interaction = remember { MutableInteractionSource() }
    val cover by rememberCover(book.coverFile)
    val tint = tintOf(book)
    val label = when {
        !book.supported -> stringResource(R.string.book_unsupported)
        book.isProtected -> stringResource(R.string.book_protected)
        else -> LibraryLogic.label(book, words, language)
    }
    val author = book.authorList.firstOrNull()
    val description = stringResource(R.string.card_description, listOfNotNull(book.displayTitle, author).joinToString(", "), label)
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            // The long-pressed card rises in place under its menu (L04).
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .pressScale(interaction)
            .clip(shape)
            .background(if (book.coverFile == null) AkTheme.colors.bg3 else tint)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = if (chosen == null) Role.Button else Role.Checkbox,
                onLongClickLabel = stringResource(R.string.book_menu),
                onLongClick = onLongPress,
                onClick = onOpen,
            )
            .clearAndSetSemantics {
                contentDescription = description
                if (chosen != null) toggleableState = ToggleableState(chosen)
            },
    ) {
        val image = cover
        if (image != null) {
            Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (book.coverFile == "") {
            // No cover: the title large, in its own script, on the tint.
            AkText(
                book.displayTitle,
                AkTheme.type.title3,
                Modifier.padding(16.dp).align(Alignment.TopStart),
                color = Color.White,
                maxLines = 5,
            )
        }
        Melt(tint, book.displayTitle.takeIf { image != null || book.coverFile == null }, author, label)
        if (chosen != null) {
            if (chosen) Box(Modifier.matchParentSize().border(3.dp, AkTheme.colors.accent, shape))
            SelectedMark(chosen, Modifier.align(Alignment.TopEnd).padding(10.dp))
        }
    }
}

/** The bottom of a card: the tint rising from transparent, white text on it. */
@Composable
private fun BoxScope.Melt(tint: Color, title: String?, author: String?, label: String) {
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to tint.copy(alpha = 0f), 0.45f to tint.copy(alpha = 0.74f), 1f to tint.copy(alpha = 0.92f)))
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 40.dp),
    ) {
        if (title != null) {
            AkText(title, AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 2)
        }
        if (author != null) {
            AkText(author, AkTheme.type.footnote, Modifier.padding(top = 2.dp), color = Color.White.copy(alpha = 0.78f), maxLines = 1)
        }
        AkText(
            label,
            AkTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            Modifier.padding(top = 6.dp),
            color = Color.White.copy(alpha = 0.86f),
            maxLines = 1,
        )
    }
}

/**
 * One row of the list layout (L13): 84 dp, the cover as a thumbnail, the
 * title, author and the same one label; the rows together form one
 * glass group with rounded ends.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun BookRow(
    book: BookEntity,
    words: LibraryLogic.LabelWords,
    language: String,
    first: Boolean,
    last: Boolean,
    chosen: Boolean? = null,
    onLongPress: () -> Unit,
    onOpen: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val cover by rememberCover(book.coverFile)
    val label = when {
        !book.supported -> stringResource(R.string.book_unsupported)
        book.isProtected -> stringResource(R.string.book_protected)
        else -> LibraryLogic.label(book, words, language)
    }
    val author = book.authorList.firstOrNull()
    val description = stringResource(R.string.card_description, listOfNotNull(book.displayTitle, author).joinToString(", "), label)
    val shape = RoundedCornerShape(
        topStart = if (first) 22.dp else 0.dp,
        topEnd = if (first) 22.dp else 0.dp,
        bottomStart = if (last) 22.dp else 0.dp,
        bottomEnd = if (last) 22.dp else 0.dp,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .glass(shape, floating = false)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = if (chosen == null) Role.Button else Role.Checkbox,
                onLongClickLabel = stringResource(R.string.book_menu),
                onLongClick = onLongPress,
                onClick = onOpen,
            )
            .clearAndSetSemantics {
                contentDescription = description
                if (chosen != null) toggleableState = ToggleableState(chosen)
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier
                .width(44.dp)
                .height(66.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(tintOf(book)),
        ) {
            val image = cover
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f)) {
            AkText(book.displayTitle, AkTheme.type.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
            author?.let { AkText(it, AkTheme.type.footnote, color = AkTheme.colors.t2, maxLines = 1) }
        }
        AkText(label, AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = AkTheme.colors.t2, maxLines = 1)
        if (chosen != null) SelectedMark(chosen)
    }
}

/** The hero card (L01): the book read last, 220 dp, its cover on its own tint. */
@Composable
internal fun HeroCard(book: BookEntity, words: LibraryLogic.LabelWords, language: String, onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val cover by rememberCover(book.coverFile)
    val tint = tintOf(book)
    val shape = RoundedCornerShape(30.dp)
    val label = LibraryLogic.label(book, words, language)
    val action = stringResource(R.string.continue_reading)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 220.dp)
            .pressScale(interaction)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(tint, tint.copy(alpha = 0.85f).compositeOverBlack())))
            .clickable(interaction, indication = null, role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics { contentDescription = "$action, ${book.displayTitle}, $label" }
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .width(112.dp)
                .height(168.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(AkTheme.colors.bg3),
        ) {
            val image = cover
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f)) {
            AkText(book.displayTitle, AkTheme.type.title3, color = Color.White, maxLines = 3)
            book.authorList.firstOrNull()?.let {
                AkText(it, AkTheme.type.subhead, Modifier.padding(top = 4.dp), color = Color.White.copy(alpha = 0.78f), maxLines = 2)
            }
            Spacer(Modifier.height(16.dp))
            AkText(label, AkTheme.type.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.86f))
        }
    }
}

private fun Color.compositeOverBlack(): Color = Color(red * alpha, green * alpha, blue * alpha, 1f)
