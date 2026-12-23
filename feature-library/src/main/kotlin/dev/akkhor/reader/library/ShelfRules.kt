package dev.akkhor.reader.library

/** What a shelf's check says about the chosen books (L11). */
internal enum class ShelfCheck { NONE, SOME, ALL }

/**
 * The checks of Add to shelf (L11) for [chosen] books: a shelf holding
 * some of them starts as [ShelfCheck.SOME] and stays exactly as it is
 * unless it is tapped.
 */
internal class ShelfChecks(chosen: Set<Long>, booksOf: Map<Long, Set<Long>>, shelves: List<Long>) {
    /** How many of the chosen books each shelf already holds. */
    val held: Map<Long, Int> = shelves.associateWith { s -> booksOf[s].orEmpty().count { it in chosen } }

    val start: Map<Long, ShelfCheck> = held.mapValues { (_, n) ->
        when (n) {
            0 -> ShelfCheck.NONE
            chosen.size -> ShelfCheck.ALL
            else -> ShelfCheck.SOME
        }
    }

    /** The check after a tap: some, all, none, and back to some where it began as some. */
    fun next(shelf: Long, now: ShelfCheck): ShelfCheck = when (now) {
        ShelfCheck.SOME -> ShelfCheck.ALL
        ShelfCheck.ALL -> ShelfCheck.NONE
        ShelfCheck.NONE -> if (start[shelf] == ShelfCheck.SOME) ShelfCheck.SOME else ShelfCheck.ALL
    }

    /** The shelves that get every chosen book. */
    fun toAdd(now: Map<Long, ShelfCheck>): List<Long> = changed(now, ShelfCheck.ALL)

    /** The shelves that lose every chosen book. */
    fun toRemove(now: Map<Long, ShelfCheck>): List<Long> = changed(now, ShelfCheck.NONE)

    private fun changed(now: Map<Long, ShelfCheck>, to: ShelfCheck) = start.keys.filter { now[it] == to && start[it] != to }
}

/** A list being reordered by a drag (L10): where the dragged row is and how far it hangs from its place. */
internal data class DragOrder(val ids: List<Long>, val dragged: Long, val offset: Float) {
    /**
     * The order after the finger moved [dy] pixels. The dragged row takes
     * a neighbour's place once it covers more than half of it; heights may
     * differ, as large text wraps.
     */
    fun moved(dy: Float, heightOf: (Long) -> Float): DragOrder {
        val next = ids.toMutableList()
        var at = next.indexOf(dragged)
        if (at < 0) return this
        var off = offset + dy
        while (at < next.lastIndex) {
            val h = heightOf(next[at + 1])
            if (h <= 0f || off <= h / 2) break
            next[at] = next[at + 1]
            next[++at] = dragged
            off -= h
        }
        while (at > 0) {
            val h = heightOf(next[at - 1])
            if (h <= 0f || off >= -h / 2) break
            next[at] = next[at - 1]
            next[--at] = dragged
            off += h
        }
        // The row stays inside the list.
        if (at == 0) off = off.coerceAtLeast(0f)
        if (at == next.lastIndex) off = off.coerceAtMost(0f)
        return DragOrder(next, dragged, off)
    }
}

/** [ids] with [id] one place up (-1) or down (+1); null when it is already at that end. */
internal fun movedBy(ids: List<Long>, id: Long, by: Int): List<Long>? {
    val from = ids.indexOf(id)
    val to = from + by
    if (from < 0 || to !in ids.indices) return null
    return ids.toMutableList().apply { add(to, removeAt(from)) }
}
