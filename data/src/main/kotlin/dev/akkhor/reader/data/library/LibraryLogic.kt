package dev.akkhor.reader.data.library

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookShelfEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.SortOrder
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

    /** Whether [book] matches the typed [query] (L08): title, authors or file name. */
    fun matches(book: BookEntity, query: String): Boolean {
        val q = fold(query)
        if (q.isEmpty()) return true
        return fold(book.displayTitle).contains(q) ||
            book.authorList.any { fold(it).contains(q) } ||
            fold(book.name).contains(q)
    }

    private val collator: Collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }

    /** Books in [order]. Titles compare whole characters (grapheme clusters) through a collator, never code units. */
    fun sort(books: List<BookEntity>, order: SortOrder): List<BookEntity> = when (order) {
        SortOrder.RECENT -> books.sortedWith(compareByDescending<BookEntity> { it.openedAt ?: 0L }.thenByDescending { it.addedAt }.thenBy { it.id })
        SortOrder.TITLE -> books.sortedWith { a, b -> collator.compare(fold(a.displayTitle), fold(b.displayTitle)) }
        SortOrder.AUTHOR -> books.sortedWith { a, b ->
            val c = collator.compare(fold(a.authorList.firstOrNull() ?: "￿"), fold(b.authorList.firstOrNull() ?: "￿"))
            if (c != 0) c else collator.compare(fold(a.displayTitle), fold(b.displayTitle))
        }
        SortOrder.ADDED -> books.sortedWith(compareByDescending<BookEntity> { it.addedAt }.thenBy { it.id })
        SortOrder.PROGRESS -> books.sortedWith(compareByDescending<BookEntity> { it.progress }.thenByDescending { it.openedAt ?: 0L })
    }

    /** The books [filter] lets through; [membership] links books and shelves. */
    fun filter(books: List<BookEntity>, filter: LibraryFilter, membership: List<BookShelfEntity>): List<BookEntity> {
        val onShelf = filter.shelfId?.let { s -> membership.filter { it.shelfId == s }.map { it.bookId }.toSet() }
        return books.filter { b ->
            (filter.formats.isEmpty() || b.format in filter.formats) &&
                (filter.statuses.isEmpty() || b.status in filter.statuses) &&
                (onShelf == null || b.id in onShelf)
        }
    }

    /** Counts for L03. Each section's counts ignore that section's own choice, so a choice never hides its neighbours. */
    data class FilterCounts(val formats: Map<String, Int>, val statuses: Map<String, Int>)

    fun counts(books: List<BookEntity>, filter: LibraryFilter, membership: List<BookShelfEntity>): FilterCounts {
        val forFormats = filter(books, filter.copy(formats = emptySet()), membership)
        val forStatuses = filter(books, filter.copy(statuses = emptySet()), membership)
        return FilterCounts(
            formats = forFormats.groupingBy { it.format }.eachCount(),
            statuses = forStatuses.groupingBy { it.status }.eachCount(),
        )
    }

    /** The words a card label uses, from the interface strings. */
    data class LabelWords(val new: String, val finished: String)

    /**
     * The card's one meta label (L01): "New", "Finished" or "48%"; PDF and
     * TXT books also name their format ("PDF · 48%"). Digits follow the
     * interface [language].
     */
    fun label(book: BookEntity, words: LabelWords, language: String): String {
        val core = when (book.status) {
            BookStatus.FINISHED -> words.finished
            BookStatus.NEW -> words.new
            else -> digits("${(book.progress * 100).roundToInt().coerceIn(0, 100)}%", language)
        }
        return when (book.format) {
            "pdf", "txt" -> "${book.format.uppercase(Locale.ROOT)} · $core"
            else -> core
        }
    }

    /** ASCII digits in [text] written in the interface [language]'s digits (X09): Bangla ০ to ৯, Hindi ० to ९. */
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
