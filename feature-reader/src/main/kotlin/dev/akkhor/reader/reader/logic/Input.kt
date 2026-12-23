package dev.akkhor.reader.reader.logic

/** The three parts of a page a tap can land on (28, 44 and 28 percent of the width, decision 17). */
enum class TapZone { PREVIOUS, CENTRE, NEXT }

fun tapZone(x: Float, width: Float): TapZone = when {
    width <= 0f -> TapZone.CENTRE
    x < width * 0.28f -> TapZone.PREVIOUS
    x >= width * 0.72f -> TapZone.NEXT
    else -> TapZone.CENTRE
}

/**
 * Hold to repeat (R09): one page on touch down, then from 400 ms at 2.5
 * pages a second, rising to 12 a second at 3 s.
 */
object HoldRepeat {
    const val FIRST_REPEAT_MS = 400L
    private const val START = 2.5
    private const val TOP = 12.0

    /** Pages a second after [heldMs] of holding. */
    fun rate(heldMs: Long): Double {
        val t = ((heldMs / 1000.0 - 0.4) / 2.6).coerceIn(0.0, 1.0)
        return START + (TOP - START) * t * t
    }

    /** How long to wait before the next page, [heldMs] after touch down. */
    fun waitMs(heldMs: Long): Long =
        if (heldMs < FIRST_REPEAT_MS) FIRST_REPEAT_MS - heldMs else (1000.0 / rate(heldMs)).toLong()
}

/** Whether a sideways drag that ended at [offset] (of [width], left is negative) turns the page: a third of the way, or a flick. */
fun dragTurns(offset: Float, velocity: Float, width: Float, flick: Float): Int {
    val by = if (offset < 0f) 1 else -1
    val along = -velocity * by
    return when {
        offset == 0f -> 0
        along <= -flick -> 0
        along >= flick || kotlin.math.abs(offset) > width / 3f -> by
        else -> 0
    }
}
