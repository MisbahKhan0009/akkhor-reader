package dev.akkhor.reader.data.library

import dev.akkhor.reader.data.db.AutoShelf
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
import java.text.CollationKey
import java.text.Collator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The Library's rules, free of Android so they run in JVM tests: Indic
 * search folding, sorting, filters and their counts, card labels, and
 * digits in the interface language.
 */
object LibraryLogic {
    private const val ZWJ = '‍'
    private const val ZWNJ = '‌'

    /**
     * Text for matching titles and authors: decomposed (so the Devanagari
     * and Bengali letters with a nukta match their base letter plus
     * nukta), without ZWJ and ZWNJ, lower case.
     */
    fun fold(text: String): String {
        val d = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder(d.length)
        for (ch in d) if (ch != ZWJ && ch != ZWNJ) sb.append(ch)
        return sb.toString().lowercase(Locale.ROOT).trim()
    }

    /**
     * A book with its text folded once: search and the title and author
     * orders read these and never fold again. [with] keeps them while the
     * title, authors and file name stay the same.
     */
    class IndexedBook internal constructor(
        val book: BookEntity,
        internal val title: String,
        internal val authors: List<String>,
        internal val name: String,
        internal val titleKey: CollationKey,
        internal val authorKey: CollationKey?,
    ) {
        internal fun sameText(other: BookEntity): Boolean =
            book.title == other.title && book.authors == other.authors && book.name == other.name

        internal fun with(other: BookEntity) = IndexedBook(other, title, authors, name, titleKey, authorKey)
    }

    /**
     * Folds books, once each: a later call folds only the books whose
     * title, authors or file name changed. Not for two threads at once.
     */
    class Index {
        // One collator per index: Android's is not safe across threads.
        private val collator: Collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }
        private var known: Map<Long, IndexedBook> = emptyMap()

        /** How many books were folded so far; tests read it. */
        var folded: Int = 0
            private set

        fun update(books: List<BookEntity>): List<IndexedBook> {
            val next = HashMap<Long, IndexedBook>(books.size * 2)
            val out = books.map { b ->
                val old = known[b.id]
                val entry = when {
                    old == null || !old.sameText(b) -> make(b)
                    old.book == b -> old
                    else -> old.with(b)
                }
                next[b.id] = entry
                entry
            }
            known = next
            return out
        }

        private fun make(book: BookEntity): IndexedBook {
            folded++
            val title = fold(book.displayTitle)
            val authors = book.authorList.map { fold(it) }
            return IndexedBook(
                book = book,
                title = title,
                authors = authors,
                name = fold(book.name),
                titleKey = collator.getCollationKey(title),
                authorKey = authors.firstOrNull()?.let { collator.getCollationKey(it) },
            )
        }
    }

    /** The books whose title, authors or file name hold the typed [query] (L08), by title. */
    fun search(books: List<IndexedBook>, query: String): List<IndexedBook> {
        val q = fold(query)
        val found = if (q.isEmpty()) books else books.filter { b -> b.title.contains(q) || b.name.contains(q) || b.authors.any { it.contains(q) } }
        return sort(found, SortOrder.TITLE)
    }

    private val byTitle = compareBy<IndexedBook> { it.titleKey }.thenBy { it.book.id }

    /** Books in [order]. Titles compare whole characters (grapheme clusters) through a collator, never code units. */
    fun sort(books: List<IndexedBook>, order: SortOrder): List<IndexedBook> = books.sortedWith(
        when (order) {
            SortOrder.RECENT -> compareByDescending<IndexedBook> { it.book.openedAt ?: 0L }.thenByDescending { it.book.addedAt }.thenBy { it.book.id }
            SortOrder.TITLE -> byTitle
            // Books without an author come last.
            SortOrder.AUTHOR -> compareBy<IndexedBook, CollationKey?>(nullsLast()) { it.authorKey }.then(byTitle)
            SortOrder.ADDED -> compareByDescending<IndexedBook> { it.book.addedAt }.thenBy { it.book.id }
            SortOrder.PROGRESS -> compareByDescending<IndexedBook> { it.book.progress }.thenByDescending { it.book.openedAt ?: 0L }.thenBy { it.book.id }
        },
    )

    /** Whether [book] is on the automatic shelf [key] ([AutoShelf]); no rows are kept for these. */
    fun onAutoShelf(book: BookEntity, key: String): Boolean = when (key) {
        AutoShelf.RECENT -> book.openedAt != null
        // Started and not finished: the shelf called "Reading".
        AutoShelf.UNFINISHED -> book.status == BookStatus.READING
        AutoShelf.FINISHED -> book.status == BookStatus.FINISHED
        else -> AutoShelf.format(book.format) == key
    }

    /** What the filter's shelf holds: a rule for an automatic shelf, book ids for a custom one, null for every book. */
    fun shelfRule(shelfId: Long?, shelves: List<ShelfCount>, booksOf: Map<Long, Set<Long>>): ((BookEntity) -> Boolean)? {
        // A shelf that is gone filters nothing, so the Library never looks empty because of it.
        val shelf = shelves.firstOrNull { it.id == shelfId } ?: return null
        val key = shelf.auto
        if (key != null) return { onAutoShelf(it, key) }
        val ids = booksOf[shelf.id].orEmpty()
        return { it.id in ids }
    }

    /** The books [filter] lets through; [onShelf] is its [shelfRule]. */
    fun filter(books: List<IndexedBook>, filter: LibraryFilter, onShelf: ((BookEntity) -> Boolean)?): List<IndexedBook> = books.filter { passes(it.book, filter, onShelf) }

    private fun passes(b: BookEntity, filter: LibraryFilter, onShelf: ((BookEntity) -> Boolean)?): Boolean =
        (filter.formats.isEmpty() || b.format in filter.formats) &&
            (filter.statuses.isEmpty() || b.status in filter.statuses) &&
            (onShelf == null || onShelf(b))

    /** Counts for L03. Each section's counts ignore that section's own choice, so a choice never hides its neighbours. */
    data class FilterCounts(val formats: Map<String, Int>, val statuses: Map<String, Int>)

    fun counts(books: List<IndexedBook>, filter: LibraryFilter, onShelf: ((BookEntity) -> Boolean)?): FilterCounts {
        val anyFormat = filter.copy(formats = emptySet())
        val anyStatus = filter.copy(statuses = emptySet())
        val formats = HashMap<String, Int>()
        val statuses = HashMap<String, Int>()
        for (i in books) {
            if (passes(i.book, anyFormat, onShelf)) formats[i.book.format] = (formats[i.book.format] ?: 0) + 1
            if (passes(i.book, anyStatus, onShelf)) statuses[i.book.status] = (statuses[i.book.status] ?: 0) + 1
        }
        return FilterCounts(formats, statuses)
    }

    /** At most [max] characters as people see them: a cut never splits a conjunct, a matra or an emoji. */
    fun limit(text: String, max: Int = 60): String {
        if (text.length <= max) return text
        var end = max
        while (end > 0 && joined(text[end - 1], text[end])) end--
        return text.substring(0, end)
    }

    /** Whether [next] belongs to the same letter as [last]. Rules of its own: phones and JDKs disagree about Indic text. */
    private fun joined(last: Char, next: Char): Boolean =
        next.isLowSurrogate() || next == ZWJ || next == ZWNJ || next.category in marks || last == ZWJ || last in VIRAMAS

    private val marks = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)

    /** The Devanagari and the Bengali virama: the next consonant joins them. */
    private const val VIRAMAS = "\u094D\u09CD"

    /** The words a card label uses, from the interface strings. */
    data class LabelWords(val new: String, val finished: String)

    /**
     * The card's one meta label (L01): "New", "Finished" or "48%"; PDF and
     * TXT books also name their format ("PDF · 48%"). A book that was
     * opened and not read further is still "New", and one that was read a
     * little is at least "1%": "0%" says neither. Digits follow the
     * interface [language].
     */
    fun label(book: BookEntity, words: LabelWords, language: String): String {
        val core = when (book.status) {
            BookStatus.FINISHED -> words.finished
            BookStatus.NEW -> words.new
            else -> if (book.progress > 0) digits("${percent(book.progress)}%", language) else words.new
        }
        return when (book.format) {
            "pdf", "txt" -> "${book.format.uppercase(Locale.ROOT)} · $core"
            else -> core
        }
    }

    /** A [progress] above nothing in whole percent, never "0%". */
    fun percent(progress: Double): Int = (progress * 100).roundToInt().coerceIn(1, 100)

    /**
     * ASCII digits in [text] written in the interface [language]'s digits
     * (X09): Bangla ০ to ৯, Hindi ० to ९. For numbers and dates only: a
     * folder or format name in [text] would change too ("Comics 2024",
     * "AZW3"), so convert the number first and join the name after.
     */
    fun digits(text: String, language: String): String {
        val zero = when (language) {
            "bn" -> '০'
            "hi" -> '०'
            else -> return text
        }
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(if (ch in '0'..'9') zero + (ch - '0') else ch)
        return sb.toString()
    }

    /** The book shown in the hero card: the one read last; null before any book was opened. */
    fun hero(books: List<BookEntity>): BookEntity? =
        books.filter { it.openedAt != null && it.status != BookStatus.FINISHED }.maxByOrNull { it.openedAt!! }
}
