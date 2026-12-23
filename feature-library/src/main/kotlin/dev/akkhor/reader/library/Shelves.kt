package dev.akkhor.reader.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.AutoShelf
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.Hairline
import java.util.Locale

/** The custom shelves; the automatic ones follow rules and take no books by hand. */
internal fun List<ShelfCount>.custom() = filter { it.auto == null }

/** The name of the automatic shelf [key] in the interface language: "Reading", "Finished", "PDF". */
@Composable
internal fun autoShelfName(key: String): String = when (key) {
    AutoShelf.RECENT -> stringResource(R.string.sort_recent)
    AutoShelf.UNFINISHED -> stringResource(R.string.status_reading)
    AutoShelf.FINISHED -> stringResource(R.string.label_finished)
    else -> key.substringAfter(':').uppercase(Locale.ROOT)
}

/** A custom shelf by its own name; an automatic one follows the interface language. */
@Composable
internal fun shelfName(shelf: ShelfCount): String = shelf.auto?.let { autoShelfName(it) } ?: shelf.name

@Composable
internal fun booksText(count: Int, language: String): String =
    pluralStringResource(R.plurals.library_books, count, LibraryLogic.digits(count.toString(), language))

/** Three small covers of a shelf, fanned (L10, L11). An empty shelf shows its plain tile. */
@Composable
internal fun ShelfFan(books: List<BookEntity>, modifier: Modifier = Modifier) {
    Box(modifier.size(52.dp, 48.dp), contentAlignment = Alignment.TopStart) {
        if (books.isEmpty()) {
            Box(Modifier.align(Alignment.Center).width(30.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(3.dp)).background(AkTheme.colors.fill2))
        }
        // The first book is on top, in the middle; the others lean out behind it.
        val places = listOf(9.dp to 0f, 18.dp to 6f, 0.dp to -6f)
        books.take(3).indices.reversed().forEach { i ->
            val (x, turn) = places[i]
            val cover by rememberCover(books[i].coverFile)
            Box(
                Modifier
                    .offset(x = x, y = if (i == 0) 0.dp else 2.dp)
                    .width(30.dp)
                    .rotate(turn)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(tintOf(books[i])),
            ) {
                cover?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}

/** The field that names a new shelf; the keyboard's Done calls [onDone]. */
@Composable
internal fun ShelfNameField(
    value: String,
    onValue: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String = stringResource(R.string.shelf_new),
) {
    val c = AkTheme.colors
    Box(modifier) {
        if (value.isEmpty()) AkText(hint, AkTheme.type.body, color = c.t3, maxLines = 1)
        BasicTextField(
            value = value,
            onValueChange = { onValue(LibraryLogic.limit(it)) },
            singleLine = true,
            textStyle = AkTheme.type.body.copy(color = c.t1),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
        )
    }
}

/** What a tap on Done in Add to shelf (L11) asks for. */
internal class ShelfChange(val add: List<Long>, val remove: List<Long>, val create: List<String>) {
    val isEmpty: Boolean get() = add.isEmpty() && remove.isEmpty() && create.isEmpty()
}

/**
 * Add to shelf (L11) for the [chosen] books: grows from the control that
 * opened it at [origin]. A shelf that holds some of them shows a dash and
 * stays as it is unless it is tapped. A new shelf is typed inline and
 * comes ticked. Done hands the changes over in one go.
 */
@Composable
internal fun BoxScope.AddToShelfSheet(
    chosen: Set<Long>,
    shelves: List<ShelfCount>,
    booksOf: Map<Long, Set<Long>>,
    fans: Map<Long, List<BookEntity>>,
    language: String,
    origin: TransformOrigin,
    onClose: () -> Unit,
    onDone: (ShelfChange) -> Unit,
) {
    val c = AkTheme.colors
    val grow = rememberGrow()
    // It shrinks back to where it came from, even if the control is gone.
    val from = remember { origin }
    val custom = shelves.custom()
    // As they were when the sheet opened: a change elsewhere does not move the checks.
    val checks = remember { ShelfChecks(chosen, booksOf, custom.map { it.id }) }
    var now by remember { mutableStateOf(checks.start) }
    var created by remember { mutableStateOf(listOf<String>()) }
    var typing by remember { mutableStateOf("") }
    val keep = {
        val name = typing.trim()
        if (name.isNotEmpty() && name !in created) created = created + name
        typing = ""
    }
    val close = { grow.close(onClose) }
    val finish = {
        if (!grow.closing) {
            // A name still in the field counts too.
            keep()
            onDone(ShelfChange(checks.toAdd(now), checks.toRemove(now), created))
            grow.close(onClose)
        }
    }
    BackHandler(onBack = close)
    val number = LibraryLogic.digits(chosen.size.toString(), language)
    val title = pluralStringResource(R.plurals.shelf_sheet_title, chosen.size, number)
    Scrim(close)
    AnimatedVisibility(
        visibleState = grow.visible,
        enter = growIn(from),
        exit = growOut(from),
        modifier = Modifier.align(Alignment.BottomCenter).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        val shape = RoundedCornerShape(36.dp)
        Column(
            Modifier
                .padding(8.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(c.glassSolid, shape)
                .blockTouches()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)
                .semantics { paneTitle = title },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoundButton(LibraryIcons.Close, stringResource(R.string.close), close)
                AkText(title, AkTheme.type.headline.copy(textAlign = TextAlign.Center), Modifier.weight(1f).semantics { heading() }, maxLines = 2)
                RoundButton(AkIcons.Check, stringResource(R.string.done), finish, filled = true)
            }
            val group = RoundedCornerShape(20.dp)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).clip(group).background(c.fill3).verticalScroll(rememberScrollState())) {
                custom.forEach { s ->
                    val check = now[s.id] ?: ShelfCheck.NONE
                    CheckRow(s.name, checkNote(check, checks.start[s.id], checks.held[s.id] ?: 0, chosen.size, s.count, language), check, fans[s.id].orEmpty()) {
                        now = now + (s.id to checks.next(s.id, check))
                    }
                    Hairline()
                }
                created.forEach { name ->
                    CheckRow(name, stringResource(R.string.shelf_new), ShelfCheck.ALL, emptyList()) { created = created - name }
                    Hairline()
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShelfNameField(typing, { typing = it }, keep, Modifier.weight(1f))
                    RoundButton(AkIcons.Plus, stringResource(R.string.shelf_add), keep, ground = c.accentTint)
                }
            }
        }
    }
}

/** The line under a shelf's name: what is there already, or what Done will do. */
@Composable
private fun checkNote(check: ShelfCheck, start: ShelfCheck?, held: Int, chosen: Int, count: Int, language: String): String {
    fun n(v: Int) = LibraryLogic.digits(v.toString(), language)
    return when {
        check == ShelfCheck.SOME -> stringResource(R.string.shelf_some_here, n(held), n(chosen))
        check == ShelfCheck.ALL && start == ShelfCheck.ALL -> stringResource(R.string.shelf_all_here)
        check == ShelfCheck.ALL -> pluralStringResource(R.plurals.shelf_will_add, chosen, n(chosen))
        start != ShelfCheck.NONE -> stringResource(R.string.shelf_will_remove)
        else -> booksText(count, language)
    }
}

@Composable
private fun CheckRow(name: String, note: String, check: ShelfCheck, fan: List<BookEntity>, onTap: () -> Unit) {
    val c = AkTheme.colors
    val state = when (check) {
        ShelfCheck.NONE -> ToggleableState.Off
        ShelfCheck.SOME -> ToggleableState.Indeterminate
        ShelfCheck.ALL -> ToggleableState.On
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .triStateToggleable(state, role = Role.Checkbox, onClick = onTap)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ShelfFan(fan)
        Column(Modifier.weight(1f)) {
            AkText(name, AkTheme.type.headline, maxLines = 1)
            AkText(note, AkTheme.type.footnote, color = c.t2, maxLines = 2)
        }
        val face = Modifier.size(26.dp).clip(CircleShape)
        Box(
            if (check == ShelfCheck.NONE) face.border(2.dp, c.t3, CircleShape) else face.background(c.accent),
            contentAlignment = Alignment.Center,
        ) {
            when (check) {
                ShelfCheck.ALL -> AkIcon(AkIcons.Check, c.onAccent, size = 16.dp)
                ShelfCheck.SOME -> AkIcon(LibraryIcons.Minus, c.onAccent, size = 16.dp)
                ShelfCheck.NONE -> Unit
            }
        }
    }
}
