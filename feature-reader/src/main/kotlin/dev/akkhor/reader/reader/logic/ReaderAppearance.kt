package dev.akkhor.reader.reader.logic

import org.json.JSONException
import org.json.JSONObject

enum class Spacing(val id: String, val lines: Float) { TIGHT("tight", 1.4f), NORMAL("normal", 1.65f), LOOSE("loose", 2f) }

/** Side margins in dp (R01 is the normal one). */
enum class Margins(val id: String, val dp: Float) { NARROW("narrow", 18f), NORMAL("normal", 28f), WIDE("wide", 44f) }

enum class BookFont(val id: String) { SERIF("serif"), SANS("sans") }

enum class PageTurnStyle(val id: String) { PAGED("paged"), SCROLL("scroll") }

/** What the footer shows. */
enum class PageLabel(val id: String) { PAGE("page"), PERCENT("percent"), OFF("off") }

/**
 * How a book looks (S05), kept as JSON on the book and, for the next new
 * book, in the settings. A null theme follows the phone's light or dark.
 * PDFs and comics have their own theme choice; null there is Original.
 */
data class ReaderAppearance(
    val theme: String? = null,
    val pageTheme: String? = null,
    /** Body text in dp. */
    val size: Int = 18,
    val spacing: Spacing = Spacing.NORMAL,
    val margins: Margins = Margins.NORMAL,
    val font: BookFont = BookFont.SERIF,
    val justify: Boolean = false,
    val turn: PageTurnStyle = PageTurnStyle.PAGED,
    val label: PageLabel = PageLabel.PAGE,
    val lockRotation: Boolean = false,
    /** A PDF as reflowed text (R07) instead of its pages. */
    val reflow: Boolean = false,
) {
    fun toJson(): String = JSONObject().apply {
        putOpt("theme", theme)
        putOpt("page_theme", pageTheme)
        put("size", size)
        put("spacing", spacing.id)
        put("margins", margins.id)
        put("font", font.id)
        put("justify", justify)
        put("turn", turn.id)
        put("label", label.id)
        put("lock_rotation", lockRotation)
        put("reflow", reflow)
    }.toString()

    /** The same look without what belongs to one book only. */
    fun forNextBook(): ReaderAppearance = copy(lockRotation = false, reflow = false)

    companion object {
        const val MIN_SIZE = 14
        const val MAX_SIZE = 32
        const val ORIGINAL = "original"

        /** Anything missing or unknown takes its default; null for text that is not an appearance at all. */
        fun fromJson(json: String?): ReaderAppearance? {
            if (json.isNullOrBlank()) return null
            val o = try {
                JSONObject(json)
            } catch (_: JSONException) {
                return null
            }
            val d = ReaderAppearance()
            fun text(key: String): String? = if (o.isNull(key)) null else o.optString(key).ifEmpty { null }
            return ReaderAppearance(
                theme = text("theme"),
                pageTheme = text("page_theme"),
                size = o.optInt("size", d.size).coerceIn(MIN_SIZE, MAX_SIZE),
                spacing = Spacing.entries.firstOrNull { it.id == text("spacing") } ?: d.spacing,
                margins = Margins.entries.firstOrNull { it.id == text("margins") } ?: d.margins,
                font = BookFont.entries.firstOrNull { it.id == text("font") } ?: d.font,
                justify = o.optBoolean("justify", d.justify),
                turn = PageTurnStyle.entries.firstOrNull { it.id == text("turn") } ?: d.turn,
                label = PageLabel.entries.firstOrNull { it.id == text("label") } ?: d.label,
                lockRotation = o.optBoolean("lock_rotation", d.lockRotation),
                reflow = o.optBoolean("reflow", d.reflow),
            )
        }
    }
}
