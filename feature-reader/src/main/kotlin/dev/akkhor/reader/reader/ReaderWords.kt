package dev.akkhor.reader.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.reader.logic.PageLabel
import dev.akkhor.reader.reader.logic.ScreenRef
import dev.akkhor.reader.reader.logic.minutesLeft
import kotlin.math.roundToInt

/** Places and numbers in words, with digits in the interface language (X09). */
internal class ReaderWords(private val text: (Int, Array<Any>) -> String, private val language: String) {
    fun number(n: Int): String = LibraryLogic.digits(n.toString(), language)

    /** The digits in a sentence from the strings, whose numbers are ASCII. */
    fun digits(sentence: String): String = LibraryLogic.digits(sentence, language)

    fun percent(progress: Double): String = text(R.string.percent, arrayOf(number((progress * 100).roundToInt().coerceIn(0, 100))))

    fun of(id: Int, vararg args: Any): String = text(id, arrayOf(*args))

    /** "Page 9 of 214", or "4%" until the pages are counted. */
    fun place(session: ReaderSession, ref: ScreenRef, progress: Double): String {
        val n = session.count?.numbers ?: return percent(progress)
        return text(R.string.page_of, arrayOf(number(n.pageOf(ref)), number(n.total)))
    }

    /** The same for a point on the side bar that is not a drawn screen. */
    fun placeAt(session: ReaderSession, progress: Double): String {
        val n = session.count?.numbers ?: return percent(progress)
        val page = ((progress * n.total).toInt() + 1).coerceIn(1, n.total.coerceAtLeast(1))
        return text(R.string.page_of, arrayOf(number(page), number(n.total)))
    }

    /** The line at the foot of the immersive page (R01); null when it is off. */
    fun footer(session: ReaderSession, ref: ScreenRef, progress: Double): String? {
        val n = session.count?.numbers
        return when (session.look.label) {
            PageLabel.OFF -> null
            PageLabel.PERCENT -> percent(progress)
            PageLabel.PAGE -> if (n == null) percent(progress) else text(R.string.footer_page, arrayOf(number(n.pageOf(ref)), number(n.total)))
        }
    }

    /** "Chapter 34 · 6 min left" under the title; the page for books without contents. */
    fun subtitle(session: ReaderSession, ref: ScreenRef, progress: Double): String {
        val chapter = session.chapters.chapterAt(progress)?.title?.takeIf { it.isNotEmpty() && it != session.row?.displayTitle }
        val end = if (chapter == null) 1.0 else session.chapters.endOf(progress)
        val left = if (session.pageView) null else minutesLeft(progress, end, session.row?.lengthChars)
        val first = chapter ?: place(session, ref, progress)
        return if (left == null) first else first + " · " + text(R.string.minutes_left, arrayOf(number(left)))
    }
}

@Composable
internal fun rememberWords(language: String): ReaderWords {
    val context = LocalContext.current
    return remember(context, language) {
        ReaderWords({ id, args -> context.getString(id, *args) }, language)
    }
}
