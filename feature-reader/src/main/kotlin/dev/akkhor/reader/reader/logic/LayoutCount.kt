package dev.akkhor.reader.reader.logic

/**
 * A finished count of one layout: [numbers], and the screen each entry of
 * the contents starts on ([chapters], in the contents' order).
 */
class LayoutCount(val numbers: PageNumbers, val chapters: List<ScreenRef>) {
    /** "3,5,6|0:0,1:2", as kept in the database. */
    fun encode(): String = numbers.encode() + "|" + chapters.joinToString(",") { "${it.unit}:${it.screen}" }

    companion object {
        /** Null when [text] does not fit a book of [units] units and [entries] entries. */
        fun decode(text: String?, units: Int, entries: Int): LayoutCount? {
            val parts = text?.split('|') ?: return null
            if (parts.size != 2) return null
            val numbers = PageNumbers.decode(parts[0], units) ?: return null
            val refs = if (parts[1].isEmpty()) emptyList() else parts[1].split(',')
            if (refs.size != entries) return null
            return LayoutCount(
                numbers,
                refs.map { r ->
                    val at = r.split(':').map { it.toIntOrNull() ?: return null }
                    if (at.size != 2) return null
                    ScreenRef(at[0], at[1])
                },
            )
        }
    }
}
