package dev.akkhor.reader.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.AutoShelf
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.RecentSearchEntity
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.LibraryLayout
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.data.settings.SortOrder
import dev.akkhor.reader.design.AkChip
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Library (L01 dark, L02 light) with the books Room knows: the hero card
 * for the book read last, shelf chips, the count and sort, and the cover
 * grid with one meta label per card. While nothing is found it is L07.
 * [language] is the interface language (digits follow it). With a
 * [query] (L08, L09) it shows recent searches, then the titles and
 * authors that match as one types; [onQuery] runs a recent search.
 * [onSheet] says when a sheet covers the bottom (the tab bar hides).
 *
 * What to show is made off the main thread ([LibraryState]); this only
 * draws it and passes taps on.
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
    val state = remember(db, settingsStore) {
        LibraryState(db.books().observeLibrary(), db.shelves().observeShelves(), db.shelves().observeMembership(), settingsStore.flow)
    }
    LaunchedEffect(state, query) { state.search(query) }
    val made by state.view.collectAsState(initial = null)
    val read by remember(settingsStore) { settingsStore.flow }.collectAsState(initial = null)
    val scan by remember(context) { Scans.observe(context) }.collectAsState(initial = ScanState(false, false, 0, 0))
    val recent by remember(db) { db.recentSearches().observe() }.collectAsState(initial = emptyList())

    val view = made ?: return
    val settings = read ?: return
    if (view.byId.isEmpty() && query == null) {
        LibraryEmpty(title, contentPadding, settings, scan, onOpenBook)
        return
    }
    LibraryBooks(title, contentPadding, language, db, settingsStore, view, settings, scan, recent, query, onQuery, onSheet, onOpenBook)
}

@Composable
private fun LibraryBooks(
    title: String,
    contentPadding: PaddingValues,
    language: String,
    db: AkkhorDatabase,
    settingsStore: Settings,
    view: LibraryView,
    settings: AppSettings,
    scan: ScanState,
    recent: List<RecentSearchEntity>,
    query: String?,
    onQuery: (String) -> Unit,
    onSheet: (Boolean) -> Unit,
    onOpenBook: (BookEntity) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val searching = query != null
    val shown = if (searching) view.found else view.shown
    val hero = if (searching) null else view.hero
    val words = LibraryLogic.LabelWords(stringResource(R.string.label_new), stringResource(R.string.label_finished))

    // What is open, by book id, so a rotation keeps it and a scan's news shows in it.
    var menuFor by remember { mutableStateOf<Long?>(null) }
    var sortOpen by remember { mutableStateOf(false) }
    var shelvesOpen by rememberSaveable { mutableStateOf(false) }
    var detailsId by rememberSaveable { mutableStateOf<Long?>(null) }
    var blockedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    // L05: the chosen books; null when not choosing.
    var selection by rememberSaveable(saver = IdSetSaver) { mutableStateOf<Set<Long>?>(null) }
    // L11: the books that go to shelves, one or several.
    var shelving by rememberSaveable(saver = IdSetSaver) { mutableStateOf<Set<Long>?>(null) }
    var toast by remember { mutableStateOf<Toast?>(null) }
    LaunchedEffect(toast) {
        toast?.let {
            delay(it.millis)
            toast = null
        }
    }
    // A chosen book that left the library (its file went missing) is not chosen any more.
    LaunchedEffect(view.byId) {
        val ids = selection ?: return@LaunchedEffect
        val gone = withContext(Dispatchers.Default) { ids.filter { it !in view.byId } }
        if (gone.isNotEmpty()) selection = selection?.minus(gone.toSet())
    }
    // The automatic shelves exist from the first books on; new formats join later.
    val reading = autoShelfName(AutoShelf.UNFINISHED)
    val finished = autoShelfName(AutoShelf.FINISHED)
    LaunchedEffect(view.formats) {
        if (view.formats.isEmpty()) return@LaunchedEffect
        val formats = view.formats.sorted().associate { AutoShelf.format(it) to it.uppercase() }
        // On from the start: Reading and PDF, as on the L10 board; the rest wait there as switches.
        val pdf = AutoShelf.format("pdf")
        db.shelves().ensureAuto(mapOf(AutoShelf.UNFINISHED to reading) + formats.filterKeys { it == pdf })
        db.shelves().ensureAuto(mapOf(AutoShelf.FINISHED to finished) + formats, enabled = false)
    }

    val removedText = stringResource(R.string.toast_removed)
    val finishedText = stringResource(R.string.toast_finished)
    val unreadText = stringResource(R.string.toast_unread)
    val shelvesText = stringResource(R.string.toast_shelves)
    val shelfDeletedText = stringResource(R.string.toast_shelf_deleted)
    val shareFailedText = stringResource(R.string.toast_share_failed)
    val folderFailedText = stringResource(R.string.toast_folder_failed)
    val shareLimitText = stringResource(R.string.toast_share_limit, LibraryLogic.digits(FileRules.MAX_SHARE.toString(), language))

    // The "+" of L01 and L14. The book is not opened: the list goes to it.
    var arrived by rememberSaveable { mutableStateOf<Long?>(null) }
    val addedText = stringResource(R.string.toast_added)
    val hiddenText = stringResource(R.string.toast_added_hidden)
    val addFailedText = stringResource(R.string.toast_add_failed)
    val folderAddedText = stringResource(R.string.toast_folder_added)
    val folderNotAddedText = stringResource(R.string.toast_folder_not_added)
    val pickers = rememberBookPickers(
        onBook = { id -> if (id != null) arrived = id else toast = Toast(addFailedText) },
        onFolder = { added -> toast = Toast(if (added) folderAddedText else folderNotAddedText) },
    )

    fun setStatus(ids: List<Long>, done: Boolean) {
        scope.launch {
            val books = db.books()
            val before = books.getAll(ids)
            if (done) books.setStatus(ids, BookStatus.FINISHED, System.currentTimeMillis()) else books.setStatus(ids, BookStatus.NEW, null)
            // Undo puts back the reading state only; a scan may have changed the rest meanwhile.
            toast = Toast(if (done) finishedText else unreadText) { books.restoreStatus(before) }
        }
    }

    fun remove(ids: List<Long>) {
        scope.launch {
            db.books().setRemoved(ids, true)
            toast = Toast(removedText) { db.books().setRemoved(ids, false) }
        }
    }

    fun share(books: List<BookEntity>) {
        scope.launch {
            if (books.size > FileRules.MAX_SHARE) {
                toast = Toast(shareLimitText)
            } else if (!shareBooks(context, books)) {
                toast = Toast(shareFailedText)
            }
        }
    }

    fun applyShelves(ids: List<Long>, change: ShelfChange) {
        if (change.isEmpty) return
        scope.launch {
            val dao = db.shelves()
            var made = emptyList<Long>()
            val before = db.withTransaction {
                made = change.create.map { dao.create(it) }
                dao.applyShelves(ids, change.add + made, change.remove)
            }
            toast = Toast(shelvesText) {
                db.withTransaction {
                    dao.restoreMembership(ids, before)
                    // The shelves made in this step go with it.
                    made.forEach { dao.delete(it) }
                }
            }
        }
    }

    // A sheet covers the bottom of the screen: the shell hides the tab bar
    // while one is open.
    val covered = detailsId != null || blockedId != null || deleteId != null || shelving != null || shelvesOpen
    val sheetOpen = covered || selection != null
    LaunchedEffect(sheetOpen) { onSheet(sheetOpen) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(enabled = sheetOpen) {
        when {
            deleteId != null -> if (!deleting) deleteId = null
            detailsId != null -> detailsId = null
            blockedId != null -> blockedId = null
            else -> selection = null
        }
    }

    val gridState = rememberLazyGridState()
    val list = settings.layout == LibraryLayout.LIST
    // L14: the compact bar comes when the large title has left; the chips
    // pin under it when their own row passes beneath.
    val barHeight = WindowInsets.statusBars.getTop(LocalDensity.current) + with(LocalDensity.current) { 52.dp.roundToPx() }
    val titleGone by remember(gridState) { derivedStateOf { gridState.firstVisibleItemIndex > 0 } }
    val chipsPinned by remember(gridState, searching, barHeight) { derivedStateOf { !searching && chipsPassed(gridState, barHeight) } }
    val inlineChips = rememberLazyListState()
    val pinnedChips = rememberLazyListState()
    LaunchedEffect(chipsPinned) {
        // The row that appears starts where the other one was scrolled to.
        val (from, to) = if (chipsPinned) inlineChips to pinnedChips else pinnedChips to inlineChips
        to.scrollToItem(from.firstVisibleItemIndex, from.firstVisibleItemScrollOffset)
    }
    val reduceMotion = LocalReduceMotion.current
    val pinnedHeight = barHeight + with(LocalDensity.current) { 64.dp.roundToPx() }
    LaunchedEffect(arrived, view) {
        // Room tells the list a moment after the book is added; until then there is nothing to go to.
        val id = arrived?.takeIf { it in view.byId } ?: return@LaunchedEffect
        val at = withContext(Dispatchers.Default) { view.shown.indexOfFirst { it.id == id } }
        toast = Toast(if (at < 0) hiddenText else addedText)
        if (at >= 0) {
            // Title, chips and count come before the books, and the hero when there is one; the book stops under the bar.
            val item = at + if (view.hero == null) 3 else 4
            if (reduceMotion) gridState.scrollToItem(item, -pinnedHeight) else gridState.animateScrollToItem(item, -pinnedHeight)
        }
        arrived = null
    }
    val chips: @Composable (LazyListState) -> Unit = { row ->
        ShelfChips(view.shelves, settings.filter.shelfId, row, onEdit = { shelvesOpen = true }) { id ->
            scope.launch { settingsStore.setFilter(settings.filter.copy(shelfId = id)) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            // L13 is one column of 84 dp rows; L01 is cards.
            columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(rememberPullToScan())
                // TalkBack stays in the sheet while one is open.
                .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (list) 0.dp else 16.dp),
        ) {
            item(span = FullLine, key = "title") {
                // The large title, 20 dp from the screen edge like every top-level screen.
                Row(
                    Modifier
                        .statusBarsPadding()
                        .padding(top = 8.dp, start = 4.dp)
                        // While choosing, "Select books" stands in this place (L05).
                        .alpha(if (selection == null) 1f else 0f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AkText(title, AkTheme.type.largeTitle, Modifier.weight(1f).heightIn(min = 52.dp).semantics { heading() }, maxLines = 1)
                    if (selection == null && !searching) AddBooksButton(pickers)
                }
            }
            if (hero != null) {
                item(span = FullLine, key = "hero") {
                    HeroCard(hero, words, language) { if (selection == null) onOpenBook(hero) }
                }
            }
            if (searching && query.isNullOrBlank()) {
                item(span = FullLine, key = "recent") {
                    RecentSearches(recent.map { it.text }, onPick = onQuery) { scope.launch { db.recentSearches().clear() } }
                }
            } else if (searching) {
                // Nothing until the first answer; then the last one stays while the next is made.
                if (view.query?.isNotBlank() == true) {
                    item(span = FullLine, key = "results") {
                        AkText(
                            if (shown.isEmpty()) stringResource(R.string.search_none) else stringResource(R.string.search_titles, booksText(shown.size, language)),
                            AkTheme.type.subhead,
                            Modifier.heightIn(min = 44.dp).padding(start = 4.dp, top = 12.dp),
                            color = AkTheme.colors.t2,
                        )
                    }
                }
            } else {
                item(span = FullLine, key = CHIPS) { chips(inlineChips) }
                item(span = FullLine, key = "count") {
                    CountRow(shown.size, settings.sort, language, scan.running, onSort = { sortOpen = true }) {
                        if (sortOpen) {
                            SortFilterPanel(
                                sort = settings.sort,
                                filter = settings.filter,
                                counts = view.counts,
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
            if (searching && query.isNullOrBlank()) return@LazyVerticalGrid
            items(shown, key = { it.id }, contentType = { "book" }) { book ->
                Box {
                    val chosen = selection?.let { book.id in it }
                    val open: () -> Unit = {
                        val ids = selection
                        if (ids != null) {
                            selection = if (book.id in ids) ids - book.id else ids + book.id
                        } else {
                            query?.let { rememberSearch(context, it) }
                            // Protected (X01) and unsupported (X03) books open their sheet instead.
                            if (!book.supported || book.isProtected) blockedId = book.id else onOpenBook(book)
                        }
                    }
                    val longPress: () -> Unit = { if (selection != null) open() else menuFor = book.id }
                    if (list) {
                        BookRow(book, words, language, first = book.id == shown.first().id, last = book.id == shown.last().id, chosen = chosen, onLongPress = longPress, onOpen = open)
                    } else {
                        BookCard(book, words, language, chosen = chosen, lifted = menuFor == book.id, onLongPress = longPress, onOpen = open)
                    }
                    if (menuFor == book.id) {
                        BookMenu(book, onDismiss = { menuFor = null }) { action ->
                            when (action) {
                                BookAction.SHARE -> share(listOf(book))
                                BookAction.DETAILS -> detailsId = book.id
                                BookAction.SELECT -> selection = setOf(book.id)
                                BookAction.TOGGLE_FINISHED -> setStatus(listOf(book.id), done = book.status != BookStatus.FINISHED)
                                BookAction.ADD_TO_SHELF -> shelving = setOf(book.id)
                                BookAction.SHOW_IN_FOLDER -> if (!showInFolder(context, book)) toast = Toast(folderFailedText)
                                BookAction.REMOVE -> remove(listOf(book.id))
                                BookAction.DELETE_FILE -> deleteId = book.id
                            }
                        }
                    }
                }
            }
        }

        val chosen = selection
        CompactBar(visible = !covered && (titleGone || chipsPinned || chosen != null)) {
            if (chosen != null) {
                // All of what the filter shows; books chosen under another filter stay chosen.
                val all = remember(chosen, shown) { shown.isNotEmpty() && shown.all { it.id in chosen } }
                SelectionHeader(allChosen = all, onDone = { selection = null }) {
                    val ids = shown.mapTo(HashSet()) { it.id }
                    selection = if (all) chosen - ids else chosen + ids
                }
            } else {
                CompactTitle(title, onTop = { scope.launch { gridState.animateScrollToItem(0) } }) {
                    if (!searching) AddBooksButton(pickers)
                }
            }
            if (chipsPinned) Box(Modifier.padding(horizontal = 16.dp)) { chips(pinnedChips) }
        }
        if (chosen != null) {
            SelectionBar(
                count = chosen.size,
                language = language,
                onShare = { share(chosen.mapNotNull { view.byId[it] }) },
                onShelf = { shelving = chosen },
                onFinished = {
                    setStatus(chosen.toList(), done = true)
                    selection = null
                },
                onRemove = {
                    remove(chosen.toList())
                    selection = null
                },
            )
        }

        detailsId?.let { id ->
            val book = view.byId[id]
            if (book == null) LaunchedEffect(id) { detailsId = null } else BookDetails(book, language) { detailsId = null }
        }
        blockedId?.let { id ->
            val book = view.byId[id]
            if (book == null) {
                LaunchedEffect(id) { blockedId = null }
            } else {
                BlockedBookSheet(book, language, onClose = { blockedId = null }, onRemove = {
                    blockedId = null
                    remove(listOf(id))
                })
            }
        }
        shelving?.let { ids ->
            AddToShelfSheet(
                chosen = ids,
                shelves = view.shelves,
                booksOf = view.booksOf,
                fans = view.fans,
                language = language,
                // From the bar's own button (L05), or from the middle, where the menu was.
                origin = if (selection != null) TransformOrigin(0.62f, 1f) else TransformOrigin(0.5f, 0.5f),
                onClose = { shelving = null },
            ) { change ->
                applyShelves(ids.toList(), change)
                selection = null
            }
        }
        if (shelvesOpen) {
            val actions = ShelfActions(
                rename = { id, name -> scope.launch { db.shelves().rename(id, name) } },
                delete = { s ->
                    scope.launch {
                        val dao = db.shelves()
                        val entity = dao.all().firstOrNull { it.id == s.id } ?: return@launch
                        val rows = dao.rowsOf(s.id)
                        dao.delete(s.id)
                        if (settings.filter.shelfId == s.id) settingsStore.setFilter(settings.filter.copy(shelfId = null))
                        toast = Toast(shelfDeletedText) { dao.restoreShelf(entity, rows) }
                    }
                },
                create = { name -> scope.launch { db.shelves().create(name) } },
                reorder = { ids -> scope.launch { db.shelves().reorder(ids) } },
                enable = { s, on ->
                    scope.launch {
                        db.shelves().setEnabled(s.id, on)
                        // The Library does not stay filtered by a chip that is gone.
                        if (!on && settings.filter.shelfId == s.id) settingsStore.setFilter(settings.filter.copy(shelfId = null))
                    }
                },
            )
            ShelvesPage(view.shelves, view.fans, language, actions) { shelvesOpen = false }
        }
        deleteId?.let { id ->
            // The book as it was when the dialog opened: that is the file it names.
            val asked = remember(id) { view.byId[id] }
            var result by remember(id) { mutableStateOf<DeleteResult?>(null) }
            if (asked == null) {
                LaunchedEffect(id) { deleteId = null }
            } else {
                DeleteConfirm(asked, busy = deleting, result = result, onCancel = { deleteId = null }) {
                    if (deleting) return@DeleteConfirm
                    deleting = true
                    scope.launch {
                        val r = deleteBook(context, asked)
                        deleting = false
                        if (r == DeleteResult.DELETED) {
                            deleteId = null
                        } else {
                            result = r
                            // The library is behind the disk: look again.
                            if (r != DeleteResult.FAILED) Scans.start(context)
                        }
                    }
                }
            }
        }
        toast?.let { t ->
            ToastBar(t, contentPadding.calculateBottomPadding()) {
                toast = null
                t.undo?.let { undo -> scope.launch { undo() } }
            }
        }
    }
}

private const val CHIPS = "chips"

private val FullLine: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

/** Whether the row of chips has gone under a bar of [barHeight] pixels. */
private fun chipsPassed(grid: LazyGridState, barHeight: Int): Boolean {
    val items = grid.layoutInfo.visibleItemsInfo
    val chips = items.firstOrNull { it.key == CHIPS }
    if (chips != null) return chips.offset.y < barHeight
    // Out of sight: above the screen, unless the title or the hero is still the first thing on it.
    val first = items.firstOrNull() ?: return false
    return first.key != "title" && first.key != "hero"
}

/** Pull to refresh: a drag down past the top by 96 dp starts a scan when the finger lifts; the count row then says it is looking. */
@Composable
private fun rememberPullToScan(): NestedScrollConnection {
    val context = LocalContext.current
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    return remember(context, threshold) {
        object : NestedScrollConnection {
            var pulled = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) pulled += available.y else if (consumed.y < 0f) pulled = 0f
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled > threshold) Scans.start(context)
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
}

/**
 * The bar over the scrolled library (L14, and L05's header): the ground
 * thins out at its lower edge, so books slide away under it. It is not
 * glass: it sits inside the screen's Haze source.
 */
@Composable
private fun CompactBar(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn(AkSprings.fade()), exit = fadeOut(AkSprings.fade())) {
        val bg = AkTheme.colors.bg
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to bg, 0.8f to bg.copy(alpha = 0.94f), 1f to bg.copy(alpha = 0f)))
                .blockTouches()
                .statusBarsPadding()
                .padding(bottom = 16.dp),
        ) { content() }
    }
}

/** L14: the 17 dp centred title, a tap on it goes back to the top; [end] is the "+" at the right. */
@Composable
private fun CompactTitle(title: String, onTop: () -> Unit, end: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.matchParentSize().clickable(interaction, indication = null, role = Role.Button, onClick = onTop),
            contentAlignment = Alignment.Center,
        ) {
            AkText(title, AkTheme.type.headline, maxLines = 1)
        }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 16.dp)) { end() }
    }
}

@Composable
private fun RecentSearches(recent: List<String>, onPick: (String) -> Unit, onClear: () -> Unit) {
    Column {
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                AkText(stringResource(R.string.search_recent), AkTheme.type.headline, Modifier.weight(1f).semantics { heading() })
                TextAction(stringResource(R.string.search_clear), onClear)
            }
            recent.forEach { text -> RecentRow(text) { onPick(text) } }
        }
        AkText(stringResource(R.string.search_local), AkTheme.type.footnote, Modifier.padding(top = 12.dp, start = 4.dp), color = AkTheme.colors.t2)
    }
}

/** The shelf chips: All, the automatic shelves that hold something, then the custom ones. */
@Composable
private fun ShelfChips(shelves: List<ShelfCount>, selected: Long?, row: LazyListState, onEdit: () -> Unit, onSelect: (Long?) -> Unit) {
    val chips = remember(shelves, selected) { shelves.filter { s -> s.enabled && (s.auto == null || s.count > 0 || s.id == selected) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A shelf that is gone filters nothing, so All is the chosen chip then.
            item { AkChip(stringResource(R.string.shelf_all), chips.none { it.id == selected }, { onSelect(null) }) }
            items(chips, key = { it.id }) { s -> AkChip(shelfName(s), selected == s.id, { onSelect(s.id) }) }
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
        AkText(
            booksText(count, language) + if (scanning) " · " + stringResource(R.string.scanning_now) else "",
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
