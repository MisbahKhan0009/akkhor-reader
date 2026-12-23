package dev.akkhor.reader.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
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
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ChosenFolders
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.LibraryLayout
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.data.settings.SortOrder
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkChip
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.design.BodyText
import dev.akkhor.reader.design.TopLevelScreen
import dev.akkhor.reader.design.pressScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Library (L01 dark, L02 light) with the books Room knows: the hero card
 * for the book read last, shelf chips, the count and sort, and the cover
 * grid with one meta label per card. While nothing is found it is L07.
 * [language] is the interface language (digits follow it). With a
 * [query] (L08, L09) it shows recent searches, then the titles and
 * authors that match on every keystroke; [onQuery] runs a recent search.
 * [onSheet] says when a sheet covers the bottom (the tab bar hides).
 */
@Composable
fun LibraryScreen(
    title: String,
    contentPadding: PaddingValues,
    language: String,
    onOpenBook: (BookEntity) -> Unit,
    query: String? = null,
    onQuery: (String) -> Unit = {},
    onSheet: (Boolean) -> Unit = {},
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
    val recent by remember(db) { db.recentSearches().observe() }.collectAsState(initial = emptyList())
    if (all.isEmpty() && query == null) {
        LibraryEmpty(title, contentPadding, settings, scan, onOpenBook)
        return
    }
    val searching = query != null
    val shown = if (searching) {
        if (query.isNullOrBlank()) emptyList() else LibraryLogic.sort(all.filter { LibraryLogic.matches(it, query) }, SortOrder.TITLE)
    } else {
        LibraryLogic.sort(LibraryLogic.filter(all, settings.filter, membership), settings.sort)
    }
    val hero = if (searching) null else LibraryLogic.hero(all)
    val words = LibraryLogic.LabelWords(stringResource(R.string.label_new), stringResource(R.string.label_finished))
    var menuFor by remember { mutableStateOf<BookEntity?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var shelfFor by remember { mutableStateOf<BookEntity?>(null) }
    var blockedFor by remember { mutableStateOf<BookEntity?>(null) }
    var shelvesOpen by remember { mutableStateOf(false) }
    val shelvesText = stringResource(R.string.toast_shelves)
    val shelfDeletedText = stringResource(R.string.toast_shelf_deleted)
    var detailsFor by remember { mutableStateOf<BookEntity?>(null) }
    // L05: the chosen books, kept across rotation; null when not selecting.
    var selection by rememberSaveable { mutableStateOf<List<Long>?>(null) }
    var shelfForMany by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<BookEntity?>(null) }
    var deleteFailed by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<UndoToast?>(null) }
    LaunchedEffect(toast?.id) {
        if (toast != null) {
            delay(5000)
            toast = null
        }
    }
    val removedText = stringResource(R.string.toast_removed)
    val finishedText = stringResource(R.string.toast_finished)
    val unreadText = stringResource(R.string.toast_unread)

    // A sheet (L06, X01, X03) covers the bottom of the screen: the shell
    // hides the tab bar while one is open.
    val sheetOpen = detailsFor != null || blockedFor != null || selection != null || deleteFor != null
    LaunchedEffect(sheetOpen) { onSheet(sheetOpen) }
    BackHandler(enabled = sheetOpen) {
        when {
            deleteFor != null -> deleteFor = null
            detailsFor != null -> detailsFor = null
            blockedFor != null -> blockedFor = null
            else -> selection = null
        }
    }
    val gridState = rememberLazyGridState()
    val list = settings.layout == LibraryLayout.LIST
    // Pull to refresh: a drag down past the top by 96 dp starts a scan
    // when the finger lifts; the count row then says it is looking.
    val pullThreshold = with(LocalDensity.current) { 96.dp.toPx() }
    val pullConnection = remember(context) {
        object : NestedScrollConnection {
            var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) pulled += available.y else if (consumed.y < 0f) pulled = 0f
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled > pullThreshold) Scans.start(context)
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    val scrolled by remember { derivedStateOf { gridState.firstVisibleItemIndex > 0 } }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            // L13 is one column of 84 dp rows; L01 is cards.
            columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.fillMaxSize().nestedScroll(pullConnection),
            state = gridState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                bottom = contentPadding.calculateBottomPadding(),
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 16.dp),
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
            if (searching && query.isNullOrBlank()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "recent") {
                    Column {
                        if (recent.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                                AkText(
                                    stringResource(R.string.search_recent),
                                    AkTheme.type.headline,
                                    Modifier.weight(1f).semantics { heading() },
                                )
                                val clearInteraction = remember { MutableInteractionSource() }
                                Box(
                                    Modifier
                                        .heightIn(min = 44.dp)
                                        .clickable(clearInteraction, indication = null, role = Role.Button) {
                                            scope.launch { db.recentSearches().clear() }
                                        }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AkText(stringResource(R.string.search_clear), AkTheme.type.subhead, color = AkTheme.colors.accentInk)
                                }
                            }
                            recent.forEach { r -> RecentRow(r.text) { onQuery(r.text) } }
                        }
                        AkText(
                            stringResource(R.string.search_local),
                            AkTheme.type.footnote,
                            Modifier.padding(top = 12.dp, start = 4.dp),
                            color = AkTheme.colors.t2,
                        )
                    }
                }
            } else if (searching) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "results") {
                    val books = pluralStringResource(R.plurals.library_books, shown.size, shown.size.toString())
                    AkText(
                        if (shown.isEmpty()) stringResource(R.string.search_none) else LibraryLogic.digits(stringResource(R.string.search_titles, books), language),
                        AkTheme.type.subhead,
                        Modifier.heightIn(min = 44.dp).padding(start = 4.dp, top = 12.dp),
                        color = AkTheme.colors.t2,
                    )
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = "chips") {
                    ShelfChips(shelves, settings.filter.shelfId, onEdit = { shelvesOpen = true }) { id ->
                        scope.launch { settingsStore.setFilter(settings.filter.copy(shelfId = id)) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "count") {
                    CountRow(shown.size, settings.sort, language, scan.running, onSort = { sortOpen = true }) {
                        if (sortOpen) {
                            SortFilterPanel(
                                sort = settings.sort,
                                filter = settings.filter,
                                counts = LibraryLogic.counts(all, settings.filter, membership),
                                language = language,
                                onSort = { scope.launch { settingsStore.setSort(it) } },
                                onFilter = { scope.launch { settingsStore.setFilter(it) } },
                                onDismiss = { sortOpen = false },
                                layout = settings.layout,
                                onLayout = { scope.launch { settingsStore.setLayout(it) } },
                            )
                        }
                    }
                }
            }
            items(shown, key = { it.id }) { book ->
                Box {
                    val chosen = selection
                    val open: () -> Unit = {
                        if (chosen != null) {
                            selection = if (book.id in chosen) chosen - book.id else chosen + book.id
                        } else {
                            if (searching) query?.let { rememberSearch(context, it) }
                            // Protected (X01) and unsupported (X03) books open their sheet instead.
                            if (!book.supported || book.isProtected) { blockedFor = book } else { onOpenBook(book) }
                        }
                    }
                    val longPress: () -> Unit = {
                        if (chosen != null) { open() } else { menuFor = book }
                    }
                    if (list) {
                        BookRow(book, words, language, first = book.id == shown.first().id, last = book.id == shown.last().id, onLongPress = longPress, onOpen = open)
                    } else {
                        BookCard(book, words, language, onLongPress = longPress, onOpen = open)
                    }
                    if (chosen != null) SelectedMark(book.id in chosen)
                    if (menuFor?.id == book.id) {
                        BookMenu(book, onDismiss = { menuFor = null }) { action ->
                            menuFor = null
                            val books = db.books()
                            when (action) {
                                BookAction.DETAILS -> detailsFor = book
                            BookAction.SELECT -> selection = listOf(book.id)
                            BookAction.DELETE_FILE -> {
                                deleteFailed = false
                                deleteFor = book
                            }
                            BookAction.ADD_TO_SHELF -> shelfFor = book
                                BookAction.TOGGLE_FINISHED -> scope.launch {
                                    val before = books.getAll(listOf(book.id))
                                    val finished = book.status != BookStatus.FINISHED
                                    if (finished) {
                                        books.setStatus(listOf(book.id), BookStatus.FINISHED, System.currentTimeMillis())
                                    } else {
                                        books.setStatus(listOf(book.id), BookStatus.NEW, null)
                                    }
                                    toast = UndoToast(if (finished) finishedText else unreadText, { books.restoreStatus(before) })
                                }
                                BookAction.REMOVE -> scope.launch {
                                    books.setRemoved(listOf(book.id), true)
                                    toast = UndoToast(removedText, { books.setRemoved(listOf(book.id), false) })
                                }
                            }
                        }
                    }
                }
            }
        }
        // L14: once the large title has scrolled away, a 17 dp centred title
        // fades in on glass; tapping it scrolls back to the top.
        AnimatedVisibility(
            visible = scrolled,
            enter = fadeIn(AkSprings.fade()),
            exit = fadeOut(AkSprings.fade()),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            val topInteraction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxWidth()
                    // The opaque glass twin: this bar sits inside the screen's
                    // Haze source, and glass never blurs its own source.
                    .background(AkTheme.colors.glassSolid)
                    .statusBarsPadding()
                    .heightIn(min = 44.dp)
                    .clickable(topInteraction, indication = null, role = Role.Button) {
                        scope.launch { gridState.animateScrollToItem(0) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                AkText(title, AkTheme.type.headline, maxLines = 1)
            }
        }
        selection?.let { ids ->
            SelectionBar(
                count = ids.size,
                language = language,
                onDone = { selection = null },
                onShelf = { if (ids.isNotEmpty()) shelfForMany = true },
                onFinished = {
                    if (ids.isNotEmpty()) {
                        scope.launch {
                            val books = db.books()
                            val before = books.getAll(ids)
                            books.setStatus(ids, BookStatus.FINISHED, System.currentTimeMillis())
                            toast = UndoToast(finishedText, { books.restoreStatus(before) })
                        }
                        selection = null
                    }
                },
                onRemove = {
                    if (ids.isNotEmpty()) {
                        scope.launch {
                            db.books().setRemoved(ids, true)
                            toast = UndoToast(removedText, { db.books().setRemoved(ids, false) })
                        }
                        selection = null
                    }
                },
            )
            if (shelfForMany) {
                AddToShelfPanel(
                    shelves = shelves,
                    // A shelf counts as ticked when every chosen book is on it.
                    member = shelves.map { it.id }.filter { s -> ids.all { b -> membership.any { it.bookId == b && it.shelfId == s } } }.toSet(),
                    onDismiss = { shelfForMany = false },
                ) { add, remove, create ->
                    shelfForMany = false
                    scope.launch {
                        val dao = db.shelves()
                        val made = create.map { dao.create(it) }
                        val before = dao.applyShelves(ids, add + made, remove)
                        toast = UndoToast(shelvesText, { dao.restoreMembership(ids, before) })
                    }
                    selection = null
                }
            }
        }
        deleteFor?.let { b ->
            DeleteConfirm(b, deleteFailed, onCancel = { deleteFor = null }) {
                scope.launch {
                    val gone = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { deleteBookFile(context, b) }
                    if (gone) {
                        b.coverFile?.takeIf { it.isNotEmpty() }?.let { dev.akkhor.reader.data.covers.Covers.file(context, it).delete() }
                        db.books().delete(listOf(b.id))
                        deleteFor = null
                    } else {
                        deleteFailed = true
                    }
                }
            }
        }
        toast?.let { t ->
            ToastBar(t, contentPadding.calculateBottomPadding()) {
                toast = null
                scope.launch { t.undo() }
            }
        }
        detailsFor?.let { d -> BookDetails(d, language) { detailsFor = null } }
        blockedFor?.let { b ->
            BlockedBookSheet(b, language, onClose = { blockedFor = null }, onRemove = {
                blockedFor = null
                scope.launch {
                    db.books().setRemoved(listOf(b.id), true)
                    toast = UndoToast(removedText, { db.books().setRemoved(listOf(b.id), false) })
                }
            })
        }
        shelfFor?.let { b ->
            AddToShelfPanel(
                shelves = shelves,
                member = membership.filter { it.bookId == b.id }.map { it.shelfId }.toSet(),
                onDismiss = { shelfFor = null },
            ) { add, remove, create ->
                shelfFor = null
                scope.launch {
                    val dao = db.shelves()
                    val made = create.map { dao.create(it) }
                    val before = dao.applyShelves(listOf(b.id), add + made, remove)
                    toast = UndoToast(shelvesText, { dao.restoreMembership(listOf(b.id), before) })
                }
            }
        }
        if (shelvesOpen) {
            ShelvesPanel(
                shelves = shelves,
                onRename = { id, name -> scope.launch { db.shelves().rename(id, name) } },
                onDelete = { s ->
                    scope.launch {
                        val dao = db.shelves()
                        val entity = dao.all().firstOrNull { it.id == s.id } ?: return@launch
                        val rows = dao.rowsOf(s.id)
                        dao.delete(s.id)
                        if (settings.filter.shelfId == s.id) settingsStore.setFilter(settings.filter.copy(shelfId = null))
                        toast = UndoToast(shelfDeletedText, { dao.restoreShelf(entity, rows) })
                    }
                },
                onCreate = { name -> scope.launch { db.shelves().create(name) } },
                onDismiss = { shelvesOpen = false },
            )
        }
    }
}

@Composable
private fun ShelfChips(shelves: List<ShelfCount>, selected: Long?, onEdit: () -> Unit, onSelect: (Long?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { AkChip(stringResource(R.string.shelf_all), selected == null, { onSelect(null) }) }
            items(shelves.filter { it.enabled }, key = { it.id }) { s ->
                AkChip(s.name, selected == s.id, { onSelect(s.id) })
            }
        }
        // The edit chip stays pinned at the right (L01) and opens Shelves (L10).
        AkChip(stringResource(R.string.shelf_edit), false, onEdit, Modifier.padding(start = 8.dp), glass = true)
    }
}

@Composable
private fun CountRow(
    count: Int,
    sort: SortOrder,
    language: String,
    scanning: Boolean,
    onSort: () -> Unit,
    panel: @Composable () -> Unit,
) {
    val sortName = sortName(sort)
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
            panel()
        }
    }
}

/** The check on a chosen card (L05), top right. */
@Composable
private fun BoxScope.SelectedMark(on: Boolean) {
    val c = AkTheme.colors
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .padding(10.dp)
            .size(28.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (on) c.accent else Color.Black.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        if (on) dev.akkhor.reader.design.AkIcon(dev.akkhor.reader.design.AkIcons.Check, c.onAccent, size = 18.dp)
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
@OptIn(ExperimentalFoundationApi::class)
internal fun BookCard(
    book: BookEntity,
    words: LibraryLogic.LabelWords,
    language: String,
    onLongPress: () -> Unit = {},
    onOpen: () -> Unit,
) {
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
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onLongClick = onLongPress,
                onClick = onOpen,
            )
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

/**
 * One row of the list layout (L13): 84 dp, the cover as a thumbnail, the
 * title, author and the same one label; the rows together form one
 * glass group with rounded ends.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun BookRow(
    book: BookEntity,
    words: LibraryLogic.LabelWords,
    language: String,
    first: Boolean,
    last: Boolean,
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
                role = Role.Button,
                onLongClick = onLongPress,
                onClick = onOpen,
            )
            .clearAndSetSemantics { contentDescription = description }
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
