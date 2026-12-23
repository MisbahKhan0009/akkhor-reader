package dev.akkhor.reader.library

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookShelfEntity
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Everything the Library screens show, ready made: composition only reads it. */
internal class LibraryView(
    /** Every book in the library, whatever the filter. */
    val byId: Map<Long, BookEntity>,
    /** The books the filter lets through, sorted. */
    val shown: List<BookEntity>,
    val hero: BookEntity?,
    /** The L03 counts. */
    val counts: LibraryLogic.FilterCounts,
    /** The formats in the library, each an automatic shelf. */
    val formats: Set<String>,
    /** Every shelf with its count, the automatic ones too, in the order of the chips: automatic first. */
    val shelves: List<ShelfCount>,
    /** The books on each custom shelf. */
    val booksOf: Map<Long, Set<Long>>,
    /** Up to three books per custom shelf, for its little fan of covers. */
    val fans: Map<Long, List<BookEntity>>,
    /** The search [found] answers; null before the first one. */
    val query: String?,
    val found: List<BookEntity>,
)

/** What a [LibraryView] is made from. */
internal data class LibraryInput(
    val books: List<BookEntity>,
    val shelves: List<ShelfCount>,
    val links: List<BookShelfEntity>,
    val filter: LibraryFilter,
    val sort: SortOrder,
    val query: String?,
)

/**
 * Makes each [LibraryView] and keeps the parts whose input did not
 * change: typing a search does not sort the library again, a new shelf
 * does not fold a title. One caller at a time.
 */
internal class LibraryMaker {
    private val index = LibraryLogic.Index()
    private var last: LibraryInput? = null
    private var indexed: List<LibraryLogic.IndexedBook> = emptyList()
    private var sorted: List<LibraryLogic.IndexedBook> = emptyList()
    private var view: LibraryView? = null

    /** How many books were folded so far; tests read it. */
    val folded: Int get() = index.folded

    /** How many times the library was sorted; tests read it. */
    var sorts: Int = 0
        private set

    fun make(input: LibraryInput): LibraryView {
        val before = last
        val old = view
        val sameBooks = before != null && before.books === input.books
        val sameShelves = sameBooks && before!!.shelves == input.shelves && before.links == input.links
        val sameSort = sameBooks && before!!.sort == input.sort
        if (!sameBooks) indexed = index.update(input.books)
        if (!sameSort) {
            sorted = LibraryLogic.sort(indexed, input.sort)
            sorts++
        }

        val byId = if (sameBooks) old!!.byId else input.books.associateBy { it.id }
        val booksOf: Map<Long, Set<Long>>
        val shelves: List<ShelfCount>
        val fans: Map<Long, List<BookEntity>>
        if (sameShelves) {
            booksOf = old!!.booksOf
            shelves = old.shelves
            fans = old.fans
        } else {
            booksOf = input.links.filter { it.bookId in byId }.groupBy({ it.shelfId }, { it.bookId }).mapValues { it.value.toSet() }
            shelves = input.shelves
                .map { s ->
                    val key = s.auto
                    // Rows are kept for custom shelves only; an automatic one is a rule.
                    val count = if (key == null) booksOf[s.id]?.size ?: 0 else input.books.count { LibraryLogic.onAutoShelf(it, key) }
                    s.copy(count = count)
                }
                .sortedWith(compareBy({ it.auto == null }, { it.position }, { it.id }))
            fans = shelves.filter { it.auto == null }.associate { s -> s.id to booksOf[s.id].orEmpty().take(3).mapNotNull { byId[it] } }
        }

        val rule = LibraryLogic.shelfRule(input.filter.shelfId, shelves, booksOf)
        val sameList = sameShelves && sameSort && before!!.filter == input.filter
        val shown = if (sameList) old!!.shown else LibraryLogic.filter(sorted, input.filter, rule).map { it.book }
        val counts = if (sameList) old!!.counts else LibraryLogic.counts(indexed, input.filter, rule)
        val found = when {
            input.query.isNullOrBlank() -> emptyList()
            sameBooks && before!!.query == input.query -> old!!.found
            else -> LibraryLogic.search(indexed, input.query).map { it.book }
        }
        last = input
        return LibraryView(
            byId = byId,
            shown = shown,
            hero = if (sameBooks) old!!.hero else LibraryLogic.hero(input.books),
            counts = counts,
            formats = if (sameBooks) old!!.formats else input.books.mapTo(HashSet()) { it.format },
            shelves = shelves,
            booksOf = booksOf,
            fans = fans,
            query = input.query,
            found = found,
        ).also { view = it }
    }
}

/**
 * The Library's state, free of Android: folding, sorting, filtering and
 * counting run on [compute], never in composition. While a new [view] is
 * made the last one stays, and inputs that arrive meanwhile are joined
 * into the next. [search] waits for a short pause in typing.
 */
internal class LibraryState(
    books: Flow<List<BookEntity>>,
    shelves: Flow<List<ShelfCount>>,
    links: Flow<List<BookShelfEntity>>,
    settings: Flow<AppSettings>,
    compute: CoroutineDispatcher = Dispatchers.Default,
    searchPause: Long = 120,
) {
    private val query = MutableStateFlow<String?>(null)

    /** The text in the search field; null when search is closed. */
    fun search(text: String?) {
        query.value = text
    }

    private val maker = LibraryMaker()

    /** Collect it once per [LibraryState]. */
    @OptIn(FlowPreview::class)
    val view: Flow<LibraryView> = combine(
        books,
        shelves,
        links,
        settings.map { it.filter to it.sort }.distinctUntilChanged(),
        query.debounce { if (it.isNullOrBlank()) 0L else searchPause },
    ) { b, s, l, (filter, sort), q -> LibraryInput(b, s, l, filter, sort, q) }
        .conflate()
        .map { maker.make(it) }
        .flowOn(compute)
}
