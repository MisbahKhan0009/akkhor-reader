package dev.akkhor.reader.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ChosenFolders
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.data.settings.SortOrder
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkChip
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.BodyText
import dev.akkhor.reader.design.TopLevelScreen
import dev.akkhor.reader.design.pressScale
import kotlinx.coroutines.launch

/**
 * Library (L01 dark, L02 light) with the books Room knows: the hero card
 * for the book read last, shelf chips, the count and sort, and the cover
 * grid with one meta label per card. While nothing is found it is L07.
 * [language] is the interface language (digits follow it).
 */
@Composable
fun LibraryScreen(
    title: String,
    contentPadding: PaddingValues,
    language: String,
    onOpenBook: (BookEntity) -> Unit,
) {
    val context = LocalContext.current
    val db = remember(context) { AkkhorDatabase.get(context) }
    val settingsStore = remember(context) { Settings(context) }
    val scope = rememberCoroutineScope()
    val books by remember(db) { db.books().observeLibrary() }.collectAsState(initial = null)
    val shelves by remember(db) { db.shelves().observeShelves() }.collectAsState(initial = emptyList())
    val membership by remember(db) { db.shelves().observeMembership() }.collectAsState(initial = emptyList())
    val settings by remember(settingsStore) { settingsStore.flow }.collectAsState(initial = AppSettings())
    val scan by remember(context) { Scans.observe(context) }.collectAsState(initial = ScanState(false, false, 0, 0))

    val all = books ?: return
    if (all.isEmpty()) {
        LibraryEmpty(title, contentPadding, settings, scan, onOpenBook)
        return
    }
    val shown = LibraryLogic.sort(LibraryLogic.filter(all, settings.filter, membership), settings.sort)
    val hero = LibraryLogic.hero(all)
    val words = LibraryLogic.LabelWords(stringResource(R.string.label_new), stringResource(R.string.label_finished))

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding(),
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
            // The large title, 20 dp from the screen edge like every top-level screen.
            AkText(
                title,
                AkTheme.type.largeTitle,
                Modifier.statusBarsPadding().padding(top = 8.dp, start = 4.dp).heightIn(min = 52.dp).semantics { heading() },
                maxLines = 1,
            )
        }
        if (hero != null) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "hero") {
                HeroCard(hero, words, language) { onOpenBook(hero) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "chips") {
            ShelfChips(shelves, settings.filter.shelfId) { id ->
                scope.launch { settingsStore.setFilter(settings.filter.copy(shelfId = id)) }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
            CountRow(shown.size, settings.sort, language, scan.running) {
                val next = SortOrder.entries[(settings.sort.ordinal + 1) % SortOrder.entries.size]
                scope.launch { settingsStore.setSort(next) }
            }
        }
        items(shown, key = { it.id }) { book ->
            BookCard(book, words, language) { onOpenBook(book) }
        }
    }
}

@Composable
private fun ShelfChips(shelves: List<ShelfCount>, selected: Long?, onSelect: (Long?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { AkChip(stringResource(R.string.shelf_all), selected == null, { onSelect(null) }) }
        items(shelves.filter { it.enabled }, key = { it.id }) { s ->
            AkChip(s.name, selected == s.id, { onSelect(s.id) })
        }
    }
}

@Composable
private fun CountRow(count: Int, sort: SortOrder, language: String, scanning: Boolean, onSort: () -> Unit) {
    val sortName = stringResource(
        when (sort) {
            SortOrder.RECENT -> R.string.sort_recent
            SortOrder.TITLE -> R.string.sort_title
            SortOrder.AUTHOR -> R.string.sort_author
            SortOrder.ADDED -> R.string.sort_added
            SortOrder.PROGRESS -> R.string.sort_progress
        },
    )
    val interaction = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        val text = pluralStringResource(R.plurals.library_books, count, count.toString())
        AkText(
            LibraryLogic.digits(text, language) + if (scanning) " · " + stringResource(R.string.scanning_now) else "",
            AkTheme.type.subhead,
            Modifier.weight(1f),
            color = AkTheme.colors.t2,
            maxLines = 1,
        )
        val label = stringResource(R.string.sort_label, sortName)
        Box(
            Modifier
                .heightIn(min = 44.dp)
                .pressScale(interaction)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onSort)
                .semantics { contentDescription = label }
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            AkText(sortName, AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), color = AkTheme.colors.accentInk)
        }
    }
}

/** The tint behind a card's text: the cover's own, else one from the title. */
private fun tintOf(book: BookEntity): Color =
    Color(book.coverTint ?: dev.akkhor.reader.data.covers.CoverTint.fromTitle(book.displayTitle))

/**
 * One cover card (L01): the cover fills the 2:3 card, and the "melt" at
 * the bottom carries the title, the author and the one meta label in
 * white on the cover's tint. Without a cover the card is the tint with
 * the title in the book's script; before the cover exists, a still
 * skeleton (X07).
 */
@Composable
private fun BookCard(book: BookEntity, words: LibraryLogic.LabelWords, language: String, onOpen: () -> Unit) {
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
            .pressScale(interaction)
            .clip(shape)
            .background(if (book.coverFile == null) AkTheme.colors.bg3 else tint)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics { contentDescription = description },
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

/** The hero card (L01): the book read last, 220 dp, its cover on its own tint. */
@Composable
private fun HeroCard(book: BookEntity, words: LibraryLogic.LabelWords, language: String, onOpen: () -> Unit) {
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

/**
 * L07: nothing found. Says what was searched and which formats count;
 * Scan again, Choose folders, and Open a file from Files.
 */
@Composable
private fun LibraryEmpty(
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
                { file.launch(arrayOf("application/pdf", "application/epub+zip", "text/plain", "application/x-mobipocket-ebook", "application/octet-stream", "application/zip", "application/x-fictionbook+xml", "application/vnd.comicbook+zip")) },
                Modifier.fillMaxWidth(),
                primary = false,
            )
        }
    }
}

/** Archive (A01). A1 placeholder. */
@Composable
fun ArchiveScreen(title: String, contentPadding: PaddingValues) {
    TopLevelScreen(title, contentPadding) {
        BodyText(stringResource(R.string.archive_placeholder))
    }
}
