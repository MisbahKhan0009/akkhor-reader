package dev.akkhor.reader.reader.logic

/**
 * Where a new pager starts. Pagers come and go while a book opens (the
 * window gets its size late, a phone is turned), and only one that has
 * shown a page knows the reader's place: until then it is the [restored]
 * one from the database.
 */
class StartPlace(private var restored: String?) {
    /** The start for a new pager; [anchor] is the place of the one it replaces. */
    fun target(anchor: String?): Target = (restored ?: anchor)?.let { Target.Place(it) } ?: Target.Screen(ScreenRef(0, 0))

    /** A page has shown the place: from here on the pager knows better. */
    fun shown() {
        restored = null
    }
}

/**
 * Scroll mode (R05): how far the current screen has moved up, between
 * minus one screen and 0. Screens change as they pass the top.
 */
class ScrollPlace(var pitch: Float) {
    var offset: Float = 0f
        private set

    /** Moves the text by [dy]. False when it met an end, or a screen that is not drawn yet. */
    fun move(dy: Float, turn: (Int) -> Turn, atEnd: Boolean): Boolean {
        var to = offset + dy
        var free = true
        when {
            to > 0f -> if (turn(-1) == Turn.MOVED) to -= pitch else { to = 0f; free = false }
            to < 0f && atEnd -> { to = 0f; free = false }
            to <= -pitch -> if (turn(1) == Turn.MOVED) to += pitch else { to = -pitch; free = false }
        }
        offset = to.coerceIn(-pitch, 0f)
        return free
    }

    fun reset() {
        offset = 0f
    }
}
