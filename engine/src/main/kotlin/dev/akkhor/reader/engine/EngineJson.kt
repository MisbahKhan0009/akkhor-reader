package dev.akkhor.reader.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parsers for the engine's JSON results (docs/api/android.md in the
 * engine repo). Later engine versions may add fields; they are ignored.
 * Missing optional fields take a plain default instead of failing.
 */
internal object EngineJson {
    fun info(json: String): BookInfo {
        val o = JSONObject(json)
        return BookInfo(
            format = BookFormat.ofId(o.stringOrNull("format")),
            title = o.stringOrNull("title"),
            authors = o.strings("authors"),
            language = o.stringOrNull("language"),
            languageGuessed = o.optBoolean("language_guessed"),
            publisher = o.stringOrNull("publisher"),
            length = o.optInt("length"),
            hasCover = o.optBoolean("has_cover"),
            reflowable = o.optBoolean("reflowable"),
            textQuality = o.doubleOrNull("text_quality"),
            needsFonts = o.optBoolean("needs_fonts"),
            bijoy = o.optBoolean("bijoy"),
        )
    }

    fun peek(json: String): PeekInfo {
        val o = JSONObject(json)
        return PeekInfo(
            formatId = o.stringOrNull("format"),
            supported = o.optBoolean("supported"),
            isProtected = o.optBoolean("protected"),
            needsPassword = o.optBoolean("password"),
            title = o.stringOrNull("title"),
            authors = o.strings("authors"),
            language = o.stringOrNull("language"),
            hasCover = o.optBoolean("has_cover"),
            errorKind = o.optInt("error"),
        )
    }

    fun outline(json: String): List<OutlineEntry> = objects(json) { o ->
        OutlineEntry(
            title = o.optString("title"),
            level = o.optInt("level"),
            locator = o.getString("locator"),
            progress = o.optDouble("progress", 0.0),
        )
    }

    fun pictures(json: String): List<Picture> = objects(json) { o ->
        Picture(
            id = o.getInt("id"),
            box = box(o.getJSONArray("box")),
            widthPx = o.optInt("width_px"),
            heightPx = o.optInt("height_px"),
            alt = o.stringOrNull("alt"),
            kind = o.optString("kind", "image"),
        )
    }

    fun paragraphs(json: String): List<Paragraph> = objects(json) { o ->
        Paragraph(
            start = o.getString("start"),
            end = o.getString("end"),
            text = o.optString("text"),
            box = box(o.getJSONArray("box")),
            kind = o.optString("kind", "paragraph"),
            level = o.optInt("level"),
        )
    }

    /** A link, or null for JSON `null` and kinds this app does not know. */
    fun link(json: String): Link? {
        if (json.isBlank() || json.trim() == "null") return null
        val o = JSONObject(json)
        val kind = when (o.optString("kind")) {
            "internal" -> Link.Kind.INTERNAL
            "external" -> Link.Kind.EXTERNAL
            "unsupported" -> Link.Kind.UNSUPPORTED
            else -> return null
        }
        return Link(
            kind = kind,
            locator = o.stringOrNull("locator"),
            url = o.stringOrNull("url"),
            start = o.optString("start"),
            end = o.optString("end"),
            note = o.stringOrNull("note"),
        )
    }

    fun range(json: String): LocatorRange {
        val o = JSONObject(json)
        return LocatorRange(o.getString("start"), o.getString("end"))
    }

    fun sentences(json: String): List<Sentence> = objects(json) { o ->
        Sentence(o.getString("start"), o.getString("end"), o.getString("text"))
    }

    fun searchBatch(json: String): SearchBatch {
        val o = JSONObject(json)
        return SearchBatch(
            hits = (o.optJSONArray("hits") ?: JSONArray()).let { hits ->
                List(hits.length()) { i ->
                    val h = hits.getJSONObject(i)
                    SearchHit(
                        start = h.getString("start"),
                        end = h.getString("end"),
                        snippet = h.optString("snippet"),
                        matchStart = h.optInt("match_start"),
                        matchEnd = h.optInt("match_end"),
                        at = h.optInt("at"),
                        inPicture = h.optBoolean("in_picture"),
                    )
                }
            },
            done = o.optBoolean("done"),
            searched = o.optDouble("searched", 0.0),
        )
    }

    /**
     * The layout options as a JSON object with only the fields that are
     * set. Written by hand so numbers come out as written ("1.7", not
     * "1.7000000476837158") on Android and on the JVM alike.
     */
    fun layoutOptions(options: LayoutOptions): String {
        val fields = buildList {
            fun num(key: String, value: Float?) {
                if (value == null) return
                require(value.isFinite()) { "$key must be a finite number, was $value" }
                add("\"$key\":$value")
            }
            fun bool(key: String, value: Boolean?) {
                if (value != null) add("\"$key\":$value")
            }
            num("text_size", options.textSize)
            num("line_height", options.lineHeight)
            num("margin_left", options.marginLeft)
            num("margin_right", options.marginRight)
            num("margin_top", options.marginTop)
            num("margin_bottom", options.marginBottom)
            num("paragraph_gap", options.paragraphGap)
            num("indent", options.indent)
            bool("justify", options.justify)
            bool("hyphenate", options.hyphenate)
            options.font?.let { add("\"font\":" + JSONObject.quote(it)) }
        }
        return fields.joinToString(",", "{", "}")
    }

    private fun <T> objects(json: String, item: (JSONObject) -> T): List<T> {
        val a = JSONArray(json)
        return List(a.length()) { item(a.getJSONObject(it)) }
    }

    private fun box(a: JSONArray): Box =
        Box(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat(), a.getDouble(3).toFloat())

    private fun JSONObject.stringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)

    private fun JSONObject.doubleOrNull(key: String): Double? =
        if (!has(key) || isNull(key)) null else getDouble(key)

    private fun JSONObject.strings(key: String): List<String> {
        val a = optJSONArray(key) ?: return emptyList()
        return List(a.length()) { a.getString(it) }
    }
}

/** Plain conversions of the engine's packed arrays, kept apart so they test on the JVM. */
internal object EnginePacking {
    /** `[x, y, w, h, ...]` as boxes; a trailing partial box is dropped. */
    fun rects(values: FloatArray): List<TextRect> =
        List(values.size / 4) { i ->
            TextRect(values[4 * i], values[4 * i + 1], values[4 * i + 2], values[4 * i + 3])
        }

    /** `[start, end, ...]` as ranges. */
    fun ranges(values: LongArray): List<TextRange> =
        List(values.size / 2) { i -> TextRange(TextPosition(values[2 * i]), TextPosition(values[2 * i + 1])) }

    /** `[start, end]` as one range; null when the array is too short. */
    fun range(values: LongArray?): TextRange? =
        if (values == null || values.size < 2) null else TextRange(TextPosition(values[0]), TextPosition(values[1]))
}
