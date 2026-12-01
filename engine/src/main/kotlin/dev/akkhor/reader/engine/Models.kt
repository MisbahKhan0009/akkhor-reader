package dev.akkhor.reader.engine

/** The engine's book formats, as `Native.format` numbers them. */
enum class BookFormat(val code: Int, val id: String) {
    PDF(0, "pdf"),
    EPUB(1, "epub"),
    TXT(2, "txt"),

    /** MOBI, AZW, AZW3 and PalmDOC. */
    MOBI(3, "mobi"),
    FB2(4, "fb2"),

    /** Comics. */
    CBZ(5, "cbz");

    /** PDF and comics show pages (page view); the others are reflowed. */
    val isPageBook: Boolean get() = this == PDF || this == CBZ

    companion object {
        fun ofCode(code: Int): BookFormat? = entries.firstOrNull { it.code == code }
        fun ofId(id: String?): BookFormat? = entries.firstOrNull { it.id == id }
    }
}

/** What `Native.info` says about an open book. Fields the app does not know are ignored. */
data class BookInfo(
    val format: BookFormat?,
    /** Null: show the file name. */
    val title: String?,
    val authors: List<String>,
    /** A language tag such as "bn", "hi" or "en". */
    val language: String?,
    /** The language was guessed from the script of the first text. */
    val languageGuessed: Boolean,
    val publisher: String?,
    /** PDF pages, EPUB chapters, 1 for a text file. */
    val length: Int,
    val hasCover: Boolean,
    /** EPUB and text always; PDFs with real text (not scans). */
    val reflowable: Boolean,
    /** PDFs with Bangla or Devanagari text: how sure the text is, 0 to 1. */
    val textQuality: Double?,
    /** Offer the font pack (L06, S06). */
    val needsFonts: Boolean,
    /** A text file typed in Bijoy, shown converted to Unicode. */
    val bijoy: Boolean,
)

/**
 * What `Native.peek` says about a file without opening the book: for a
 * library scan and the X01, X02, X03 and X10 screens.
 */
data class PeekInfo(
    /** "pdf", "epub", "mobi", "fb2", "cbz", "txt"; or "kfx", "topaz", "cbr", "cb7" (named, not read); null when unknown. */
    val formatId: String?,
    /** False: X03 (not supported). */
    val supported: Boolean,
    /** DRM: X01. Title, authors and cover may still be there. */
    val isProtected: Boolean,
    /** A PDF with a user password: X10. */
    val needsPassword: Boolean,
    val title: String?,
    val authors: List<String>,
    val language: String?,
    /** [Engine.renderPeekCover] can draw a cover. */
    val hasCover: Boolean,
    /** The error kind opening the file would give; [EngineError.NONE] when it opens. */
    val errorKind: Int,
) {
    /** The format when the engine reads it; null for KFX, Topaz, CBR, CB7 and unknown files. */
    val format: BookFormat? get() = BookFormat.ofId(formatId)

    /** Opening the file would work (perhaps after a password). */
    val opens: Boolean get() = errorKind == EngineError.NONE
}

/** The size of what a render call drew, in pixels. */
data class DrawnSize(val width: Int, val height: Int) {
    companion object {
        /** From the packed `(width shl 32) or height`; null for 0 (nothing to draw) or less. */
        fun unpack(packed: Long): DrawnSize? =
            if (packed <= 0L) null else DrawnSize((packed ushr 32).toInt(), (packed and 0xFFFF_FFFFL).toInt())
    }
}

/** A page's size: PDF points, comic pixels. */
data class PageSize(val width: Float, val height: Float)

/** One entry of the table of contents (any format). */
data class OutlineEntry(
    val title: String,
    /** Nesting level, 0 at the top. */
    val level: Int,
    /** Where it leads: a page place for PDFs (`convertLocator` for Reflow), else a reflow place. */
    val locator: String,
    /** What `progressOf` gives for [locator]: put knots on the side bar with it. */
    val progress: Double,
)

/** A box as left, top, right, bottom (pixels of a laid-out screen). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

/** A picture on a laid-out screen (`picturesOnScreen`): a tap in [box] opens figure zoom (R08). */
data class Picture(
    /** The picture's block in its chapter: the same for any layout. */
    val id: Int,
    val box: Box,
    /** The picture's own size (a PDF region at 2 pixels a point). */
    val widthPx: Int,
    val heightPx: Int,
    val alt: String?,
    /** "image", or "table" for a wide PDF table drawn as a picture. */
    val kind: String,
) {
    val isTable: Boolean get() = kind == "table"
}

/** One paragraph on a laid-out screen (`paragraphsOnScreen`): one TalkBack node. */
data class Paragraph(
    val start: String,
    val end: String,
    /** The text on this screen; a picture's alt text. */
    val text: String,
    val box: Box,
    /** "paragraph", "heading", "quote", "list" or "picture". */
    val kind: String,
    /** 1 to 6 for headings, 0 for the others. */
    val level: Int,
)

/** A link under a tap (`linkAt`). */
data class Link(
    val kind: Kind,
    /** Where an internal link leads; null when the target is not in the book. */
    val locator: String?,
    /** An http, https, mailto or tel address for external links. */
    val url: String?,
    /** The link's own text. */
    val start: String,
    val end: String,
    /** The footnote's text (up to 1,000 characters): show a pop-up, not a jump. */
    val note: String?,
) {
    enum class Kind {
        INTERNAL,
        EXTERNAL,

        /** Another scheme (javascript:, file:, content:, intent:): never opened. */
        UNSUPPORTED,
    }
}

/** A range between two locators: a highlight, a found quote. */
data class LocatorRange(val start: String, val end: String)

/**
 * A text position packed into one Long, as the engine gives it: block (or
 * PDF page) in the high 32 bits, UTF-8 byte offset in the low 32 bits.
 * Positions compare like the numbers.
 */
@JvmInline
value class TextPosition(val packed: Long) : Comparable<TextPosition> {
    /** The block of a reflowed chapter, or the page of a PDF position. */
    val major: Int get() = (packed ushr 32).toInt()

    /** UTF-8 byte offset inside the block or page. */
    val offset: Int get() = (packed and 0xFFFF_FFFFL).toInt()

    override fun compareTo(other: TextPosition): Int = packed.compareTo(other.packed)

    companion object {
        fun of(major: Int, offset: Int): TextPosition =
            TextPosition((major.toLong() shl 32) or (offset.toLong() and 0xFFFF_FFFFL))
    }
}

/** A run of text between two positions. */
data class TextRange(val start: TextPosition, val end: TextPosition)

/** A box as x, y, width, height: pixels (laid-out screen) or PDF points (page view). */
data class TextRect(val x: Float, val y: Float, val width: Float, val height: Float)

/** A sentence for read aloud. */
data class Sentence(val start: String, val end: String, val text: String)

/** One search hit. Locators for [start] and [end]; the match in [snippet] is in UTF-16 units. */
data class SearchHit(
    val start: String,
    val end: String,
    val snippet: String,
    val matchStart: Int,
    val matchEnd: Int,
    /** Chapter (reflowed books) or page (PDFs). */
    val at: Int,
    /** The text is in a picture: show the picture, not a highlight. */
    val inPicture: Boolean,
)

/** One batch of a whole-book search. */
data class SearchBatch(
    val hits: List<SearchHit>,
    /** Nothing more to find. */
    val done: Boolean,
    /** Share of the book looked at, 0 to 1. */
    val searched: Double,
)

/**
 * How reflowed text is laid out (`layoutChapter`). Every field is
 * optional: null leaves the engine's default. Changing any of them keeps
 * the place, since locators do not depend on layout.
 */
data class LayoutOptions(
    /** Body text in pixels (engine default 46). */
    val textSize: Float? = null,
    /** Multiple of the text size (1.7). */
    val lineHeight: Float? = null,
    /** Pixels (72, 72, 96, 96). */
    val marginLeft: Float? = null,
    val marginRight: Float? = null,
    val marginTop: Float? = null,
    val marginBottom: Float? = null,
    /** Em (0.6). */
    val paragraphGap: Float? = null,
    /** First-line indent in em; null keeps the book's. */
    val indent: Float? = null,
    /** Both edges straight (false). */
    val justify: Boolean? = null,
    /** English words at line ends (true); other scripts never. */
    val hyphenate: Boolean? = null,
    /** A family registered with [Engine.registerFontFamily]. */
    val font: String? = null,
) {
    /** The JSON object the engine reads; only the fields that are set. */
    fun toJson(): String = EngineJson.layoutOptions(this)

    companion object {
        val Default = LayoutOptions()
    }
}
