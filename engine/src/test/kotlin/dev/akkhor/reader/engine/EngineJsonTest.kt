package dev.akkhor.reader.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The JSON samples are the ones in the engine's docs/api/android.md at the pinned commit. */
class EngineJsonTest {
    @Test
    fun infoFromTheApiDoc() {
        val json = """{"format":"pdf","title":"নদীর ধারে একটি গ্রাম","authors":[],"language":"bn",
            "language_guessed":true,"publisher":null,"length":4,"has_cover":true,
            "reflowable":true,"text_quality":1.0000,"needs_fonts":false,"bijoy":false}"""
        val info = EngineJson.info(json)
        assertEquals(BookFormat.PDF, info.format)
        assertEquals("নদীর ধারে একটি গ্রাম", info.title)
        assertEquals(emptyList<String>(), info.authors)
        assertEquals("bn", info.language)
        assertTrue(info.languageGuessed)
        assertNull(info.publisher)
        assertEquals(4, info.length)
        assertTrue(info.hasCover)
        assertTrue(info.reflowable)
        assertEquals(1.0, info.textQuality!!, 0.0)
        assertFalse(info.needsFonts)
        assertFalse(info.bijoy)
    }

    @Test
    fun infoWithNullsAndUnknownFields() {
        val json = """{"format":"cbz","title":null,"authors":["A","B"],"language":null,
            "language_guessed":false,"publisher":"P","length":12,"has_cover":false,
            "reflowable":false,"text_quality":null,"needs_fonts":true,"bijoy":false,
            "something_new":{"x":1}}"""
        val info = EngineJson.info(json)
        assertEquals(BookFormat.CBZ, info.format)
        assertNull(info.title)
        assertEquals(listOf("A", "B"), info.authors)
        assertNull(info.language)
        assertEquals("P", info.publisher)
        assertNull(info.textQuality)
        assertTrue(info.needsFonts)
    }

    @Test
    fun infoWithAnUnknownFormatOrMissingFields() {
        val info = EngineJson.info("""{"format":"djvu","length":3}""")
        assertNull(info.format)
        assertEquals(3, info.length)
        assertNull(info.title)
        assertNull(info.textQuality)
        assertEquals(emptyList<String>(), info.authors)
    }

    @Test
    fun peekFromTheApiDoc() {
        val json = """{"format":"epub","supported":true,"protected":true,"password":false,
            "title":"The River Village","authors":["Akkhor Test"],"language":"en",
            "has_cover":true,"error":2}"""
        val p = EngineJson.peek(json)
        assertEquals("epub", p.formatId)
        assertEquals(BookFormat.EPUB, p.format)
        assertTrue(p.supported)
        assertTrue(p.isProtected)
        assertFalse(p.needsPassword)
        assertEquals("The River Village", p.title)
        assertEquals(listOf("Akkhor Test"), p.authors)
        assertEquals("en", p.language)
        assertTrue(p.hasCover)
        assertEquals(EngineError.PROTECTED, p.errorKind)
        assertFalse(p.opens)
    }

    @Test
    fun peekOfANamedButUnreadFormat() {
        val p = EngineJson.peek(
            """{"format":"kfx","supported":false,"protected":false,"password":false,
            "title":null,"authors":[],"language":null,"has_cover":false,"error":5}""",
        )
        assertEquals("kfx", p.formatId)
        assertNull(p.format)
        assertFalse(p.supported)
        assertEquals(EngineError.UNSUPPORTED, p.errorKind)
        val unknown = EngineJson.peek("""{"format":null,"supported":false,"error":9}""")
        assertNull(unknown.formatId)
        assertEquals(EngineError.UNKNOWN_FORMAT, unknown.errorKind)
        val fine = EngineJson.peek("""{"format":"pdf","supported":true,"password":true,"error":3}""")
        assertTrue(fine.needsPassword)
        assertEquals(EngineError.PASSWORD_NEEDED, fine.errorKind)
    }

    @Test
    fun outlineFromTheApiDoc() {
        val json = """[{"title":"প্রথম অধ্যায়: সকাল","level":0,"locator":"akkhor:1/c0/b0/o0","progress":0},
            {"title":"দ্বিতীয় অধ্যায়: হাট","level":0,"locator":"akkhor:1/c1/b0/o0","progress":0.3667}]"""
        val o = EngineJson.outline(json)
        assertEquals(2, o.size)
        assertEquals(OutlineEntry("প্রথম অধ্যায়: সকাল", 0, "akkhor:1/c0/b0/o0", 0.0), o[0])
        assertEquals("akkhor:1/c1/b0/o0", o[1].locator)
        assertEquals(0.3667, o[1].progress, 0.0)
        assertTrue(EngineJson.outline("[]").isEmpty())
    }

    @Test
    fun picturesFromTheApiDoc() {
        val json = """[{"id":12,"box":[160,420.5,560,620.5],"width_px":600,"height_px":300,
            "alt":"A river at dusk","kind":"image"}]"""
        val p = EngineJson.pictures(json).single()
        assertEquals(12, p.id)
        assertEquals(Box(160f, 420.5f, 560f, 620.5f), p.box)
        assertEquals(600, p.widthPx)
        assertEquals(300, p.heightPx)
        assertEquals("A river at dusk", p.alt)
        assertFalse(p.isTable)
        val table = EngineJson.pictures("""[{"id":3,"box":[0,0,10,10],"width_px":1,"height_px":1,"alt":null,"kind":"table"}]""")
        assertTrue(table.single().isTable)
        assertNull(table.single().alt)
    }

    @Test
    fun paragraphsFromTheApiDoc() {
        val json = """[{"start":"akkhor:1/c0/b0/o0","end":"akkhor:1/c0/b0/o70","text":"প্রথম অধ্যায়: অক্ষরের কথা",
            "box":[72,96,648,174.2],"kind":"heading","level":1}]"""
        val p = EngineJson.paragraphs(json).single()
        assertEquals("akkhor:1/c0/b0/o0", p.start)
        assertEquals("akkhor:1/c0/b0/o70", p.end)
        assertEquals("প্রথম অধ্যায়: অক্ষরের কথা", p.text)
        assertEquals(Box(72f, 96f, 648f, 174.2f), p.box)
        assertEquals("heading", p.kind)
        assertEquals(1, p.level)
    }

    @Test
    fun linkFromTheApiDoc() {
        val json = """{"kind": "internal", "locator": "akkhor:1/c4/b2/o0", "url": null,
            "start": "akkhor:1/c0/b5/o120", "end": "akkhor:1/c0/b5/o121",
            "note": "1 People believe the banyan tree is two hundred years old."}"""
        val l = EngineJson.link(json)!!
        assertEquals(Link.Kind.INTERNAL, l.kind)
        assertEquals("akkhor:1/c4/b2/o0", l.locator)
        assertNull(l.url)
        assertEquals("akkhor:1/c0/b5/o120", l.start)
        assertEquals("akkhor:1/c0/b5/o121", l.end)
        assertEquals("1 People believe the banyan tree is two hundred years old.", l.note)
    }

    @Test
    fun externalUnsupportedAndUnknownLinks() {
        val ext = EngineJson.link("""{"kind":"external","locator":null,"url":"https://example.org","start":"a","end":"b","note":null}""")!!
        assertEquals(Link.Kind.EXTERNAL, ext.kind)
        assertEquals("https://example.org", ext.url)
        assertNull(ext.note)
        val js = EngineJson.link("""{"kind":"unsupported","url":null,"start":"a","end":"b"}""")!!
        assertEquals(Link.Kind.UNSUPPORTED, js.kind)
        assertNull(EngineJson.link("""{"kind":"telepathy","start":"a","end":"b"}"""))
        assertNull(EngineJson.link("null"))
    }

    @Test
    fun quoteRange() {
        assertEquals(
            LocatorRange("akkhor:1/c2/b4/o10", "akkhor:1/c2/b4/o42"),
            EngineJson.range("""{"start":"akkhor:1/c2/b4/o10","end":"akkhor:1/c2/b4/o42"}"""),
        )
    }

    @Test
    fun sentences() {
        val json = """[{"start":"akkhor:1/c0/b1/o0","end":"akkhor:1/c0/b1/o58","text":"ভাষা আমাদের পরিচয়ের সবচেয়ে গভীর চিহ্ন।"},
            {"start":"akkhor:1/c0/b1/o58","end":"akkhor:1/c0/b2/o0","text":"Next."}]"""
        val s = EngineJson.sentences(json)
        assertEquals(2, s.size)
        assertEquals("akkhor:1/c0/b1/o0", s[0].start)
        assertEquals("akkhor:1/c0/b1/o58", s[0].end)
        assertEquals("ভাষা আমাদের পরিচয়ের সবচেয়ে গভীর চিহ্ন।", s[0].text)
        assertEquals("Next.", s[1].text)
        assertEquals(emptyList<Sentence>(), EngineJson.sentences("[]"))
    }

    @Test
    fun searchBatch() {
        val json = """{"hits":[{"start":"akkhor:1/p7/o0","end":"akkhor:1/p7/o12","snippet":"… the river …",
            "match_start":2,"match_end":7,"at":7,"in_picture":false},
            {"start":"akkhor:1/c3/b2/o5","end":"akkhor:1/c3/b2/o9","snippet":"table","match_start":0,
            "match_end":5,"at":3,"in_picture":true}],"done":false,"searched":0.25}"""
        val b = EngineJson.searchBatch(json)
        assertEquals(2, b.hits.size)
        assertFalse(b.done)
        assertEquals(0.25, b.searched, 0.0)
        val h = b.hits[0]
        assertEquals("akkhor:1/p7/o0", h.start)
        assertEquals("akkhor:1/p7/o12", h.end)
        assertEquals("… the river …", h.snippet)
        assertEquals(2, h.matchStart)
        assertEquals(7, h.matchEnd)
        assertEquals(7, h.at)
        assertFalse(h.inPicture)
        assertTrue(b.hits[1].inPicture)
    }

    @Test
    fun lastSearchBatch() {
        val b = EngineJson.searchBatch("""{"hits":[],"done":true,"searched":1}""")
        assertTrue(b.done)
        assertTrue(b.hits.isEmpty())
        assertEquals(1.0, b.searched, 0.0)
    }

    @Test
    fun defaultLayoutOptionsAreAnEmptyObject() {
        assertEquals("{}", LayoutOptions.Default.toJson())
    }

    @Test
    fun layoutOptionsWriteOnlyWhatIsSet() {
        val json = LayoutOptions(textSize = 52f, lineHeight = 1.6f, justify = false, font = "Literata").toJson()
        assertEquals("""{"text_size":52.0,"line_height":1.6,"justify":false,"font":"Literata"}""", json)
        val o = JSONObject(json)
        assertEquals(52.0, o.getDouble("text_size"), 0.0)
        assertEquals(1.6, o.getDouble("line_height"), 1e-6)
        assertFalse(o.has("indent"))
    }

    @Test
    fun everyLayoutOptionHasItsEngineName() {
        val o = JSONObject(
            LayoutOptions(
                textSize = 46f, lineHeight = 1.7f,
                marginLeft = 72f, marginRight = 72f, marginTop = 96f, marginBottom = 96f,
                paragraphGap = 0.6f, indent = 1.5f, justify = true, hyphenate = false,
                font = "Hind \"Siliguri\"",
            ).toJson(),
        )
        val names = o.keys().asSequence().toSet()
        assertEquals(
            setOf(
                "text_size", "line_height", "margin_left", "margin_right", "margin_top", "margin_bottom",
                "paragraph_gap", "indent", "justify", "hyphenate", "font",
            ),
            names,
        )
        assertEquals("Hind \"Siliguri\"", o.getString("font"))
        assertTrue(o.getBoolean("justify"))
        assertFalse(o.getBoolean("hyphenate"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun layoutOptionsRefuseNonNumbers() {
        LayoutOptions(textSize = Float.NaN).toJson()
    }
}
