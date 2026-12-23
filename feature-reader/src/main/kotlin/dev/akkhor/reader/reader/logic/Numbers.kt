package dev.akkhor.reader.reader.logic

/** Screens in every unit of a book for one layout: page numbers across the whole book. */
class PageNumbers(private val counts: IntArray) {
    private val before = IntArray(counts.size + 1).also { sums ->
        counts.forEachIndexed { i, n -> sums[i + 1] = sums[i] + n }
    }

    val total: Int get() = before.last()

    /** The page number of [ref], from 1. */
    fun pageOf(ref: ScreenRef): Int {
        val unit = ref.unit.coerceIn(0, (counts.size - 1).coerceAtLeast(0))
        return (before[unit] + ref.screen + 1).coerceIn(1, total.coerceAtLeast(1))
    }

    /** The screen that is page [page] (from 1). */
    fun refOf(page: Int): ScreenRef {
        val index = (page - 1).coerceIn(0, (total - 1).coerceAtLeast(0))
        var unit = java.util.Arrays.binarySearch(before, index)
        if (unit < 0) unit = -unit - 2
        // Empty units share a start; the page is in the one that has screens.
        while (unit < counts.size - 1 && counts[unit] == 0) unit++
        return ScreenRef(unit, index - before[unit])
    }

    /** "3,5,6", as kept in the database. */
    fun encode(): String = counts.joinToString(",")

    companion object {
        /** Null when [text] is not the counts of [units] units. */
        fun decode(text: String?, units: Int): PageNumbers? {
            if (text.isNullOrEmpty()) return null
            val parts = text.split(',')
            if (parts.size != units) return null
            val counts = IntArray(units)
            parts.forEachIndexed { i, p ->
                counts[i] = p.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            }
            return PageNumbers(counts)
        }
    }
}

/**
 * Names one layout of a book: everything that moves words between
 * screens, and the engine that did it. Counts stored under another key
 * are not used.
 */
fun layoutKey(width: Int, height: Int, options: String, engine: String): String = "$engine|$width x $height|$options"

/** The number a person typed, in ASCII, Bangla or Hindi digits; null when it is not one. */
fun typedNumber(text: String): Int? {
    val t = text.trim().trim('%')
    if (t.isEmpty() || t.length > 7) return null
    var n = 0
    for (ch in t) {
        val d = when (ch) {
            in '0'..'9' -> ch - '0'
            in '০'..'৯' -> ch - '০'
            in '०'..'९' -> ch - '०'
            else -> return null
        }
        n = n * 10 + d
    }
    return n
}

/** Reading minutes left between two places of a book of [characters]; null when its length is unknown. */
fun minutesLeft(from: Double, to: Double, characters: Int?): Int? {
    if (characters == null || characters <= 0 || to <= from) return null
    return kotlin.math.ceil((to - from) * characters / CHARACTERS_A_MINUTE).toInt().coerceAtLeast(1)
}

/** About 200 words of five letters and a space. */
private const val CHARACTERS_A_MINUTE = 1200.0
