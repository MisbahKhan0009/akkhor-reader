package dev.akkhor.reader.reader.logic

import kotlin.math.abs

/** One entry of the contents. */
data class Chapter(val title: String, val level: Int, val locator: String, val progress: Double)

/** The contents of a book against the reader's place: knots on the side bar, the current row, labels. */
class Chapters(val all: List<Chapter>) {
    /** What the side bar shows: the top level, or the level under it when the top has one entry (the book's title). */
    val knots: List<Chapter> = run {
        val top = all.minOfOrNull { it.level } ?: 0
        val first = all.filter { it.level == top }
        if (first.size > 1) first else all.filter { it.level <= top + 1 }
    }

    /** The entry [progress] is in, or null before the first. */
    fun indexAt(progress: Double): Int = lastAtOrBefore(all, progress)

    fun knotAt(progress: Double): Int = lastAtOrBefore(knots, progress)

    fun chapterAt(progress: Double): Chapter? = knots.getOrNull(knotAt(progress))

    /** Where the chapter at [progress] ends. */
    fun endOf(progress: Double): Double = knots.getOrNull(knotAt(progress) + 1)?.progress ?: 1.0

    /** Many chapters draw as thin ticks: some two are under 8 dp apart on a bar of [barDp]. */
    fun isDense(barDp: Float): Boolean =
        knots.size > 1 && (barDp / knots.size < 8f)

    /** The knot within [reach] of [progress], to snap to; null when none is that near. */
    fun snap(progress: Double, reach: Double): Chapter? =
        knots.minByOrNull { abs(it.progress - progress) }?.takeIf { abs(it.progress - progress) <= reach }

    private fun lastAtOrBefore(list: List<Chapter>, progress: Double): Int {
        var low = 0
        var high = list.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (list[mid].progress <= progress + 1e-9) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    companion object {
        /** The chapter's own number, when its title has one, for the short label beside its knot. */
        fun shortLabel(title: String): String? = NUMBER.find(title)?.value

        private val NUMBER = Regex("[0-9০-৯०-९]{1,4}")
    }
}
