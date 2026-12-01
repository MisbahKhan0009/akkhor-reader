package dev.akkhor.reader.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** A colour from CSS `rgba(r, g, b, a)` notation, as the boards write them. */
internal fun rgba(r: Int, g: Int, b: Int, a: Float = 1f): Color = Color(r, g, b, (a * 255f + 0.5f).toInt())

/**
 * The interface colours of board F01 (names follow the kit: `--bg` is
 * [bg], `--t1` is [t1], ...). Screens use these tokens, never raw hex.
 */
@Immutable
data class AkColors(
    val isDark: Boolean,
    /** `--bg` Ground behind everything. */
    val bg: Color,
    /** `--bg2` Solid raised surface: editorial card, keyboard. */
    val bg2: Color,
    /** `--bg3` Pressed solid, skeleton blocks. */
    val bg3: Color,
    /** `--t1` Primary text, icons. */
    val t1: Color,
    /** `--t2` Secondary text, metadata. */
    val t2: Color,
    /** `--t3` Disabled, chevrons. Never for reading. */
    val t3: Color,
    /** `--sep` 0.5 dp hairline. */
    val separator: Color,
    /** `--f1` Chip, segmented track, icon tile. */
    val fill1: Color,
    /** `--f2` Switch off, slider track, grabber. */
    val fill2: Color,
    /** `--f3` Pressed row, group inside a sheet. */
    val fill3: Color,
    /** `--ac` Orange fills: primary button, switch on, progress. */
    val accent: Color,
    /** `--ac-ink` Orange text and the selected tab (#9A4A00 on light, never #FF8D28). */
    val accentInk: Color,
    /** `--ac-on` Label on orange, never white. */
    val onAccent: Color,
    /** `--ac-pr` Pressed orange fill. */
    val accentPressed: Color,
    /** `--ac-tint` Selected chip, held arrow ring. */
    val accentTint: Color,
    /** `--red` Destructive only. */
    val red: Color,
    /** `--seg` Segmented thumb, open icon button. */
    val segment: Color,
    /** `--card` Card tint. */
    val card: Color,
    /** `--lens` The selected tab's lens. */
    val lens: Color,
    /** `--tabbg` Tab bar glass tint. */
    val tabBar: Color,
    /** `--scrim` Behind sheets and dialogs. */
    val scrim: Color,
    /** `--gbg` Regular glass tint. */
    val glass: Color,
    /** `--gtx` Text-carrying glass tint (menus, sheets, toasts). */
    val glassText: Color,
    /** `--gsolid` Opaque twin of glass, used when blur is off. */
    val glassSolid: Color,
    /** `--r1`, `--r2`, `--r3` Rim light stops (upper left, middle, lower right). */
    val rim1: Color,
    val rim2: Color,
    val rim3: Color,
    /** `--sh` Top sheen strength. */
    val sheen: Float,
    /** `--gsh` Glass shadow: a wide soft one and a tight one. */
    val shadowWide: ShadowToken,
    val shadowTight: ShadowToken,
    /** `--bv1`, `--bv2` Bevel face, top to bottom. */
    val bevelTop: Color,
    val bevelBottom: Color,
    /** `--bvr`, `--bvr2` Bevel rim, top and bottom. */
    val bevelRimTop: Color,
    val bevelRimBottom: Color,
    /** `--bvin` Bevel inner shadow. */
    val bevelInner: Color,
)

/** A CSS box shadow `0 y blur color` in dp. */
@Immutable
data class ShadowToken(val offsetY: Float, val blur: Float, val color: Color)

val DarkColors = AkColors(
    isDark = true,
    bg = Color(0xFF131316),
    bg2 = Color(0xFF1D1D20),
    bg3 = Color(0xFF2C2C31),
    t1 = Color(0xFFF5F5F7),
    t2 = Color(0xFFA1A1A6),
    t3 = Color(0xFF6C6C71),
    separator = rgba(84, 84, 88, .6f),
    fill1 = rgba(120, 120, 128, .24f),
    fill2 = rgba(120, 120, 128, .36f),
    fill3 = rgba(120, 120, 128, .14f),
    accent = Color(0xFFFF9230),
    accentInk = Color(0xFFFF9230),
    onAccent = Color(0xFF1D1D1F),
    accentPressed = Color(0xFFE57F22),
    accentTint = rgba(255, 146, 48, .18f),
    red = Color(0xFFFF7A7D),
    segment = Color(0xFF636366),
    card = rgba(255, 255, 255, .06f),
    lens = rgba(255, 255, 255, .10f),
    tabBar = rgba(30, 30, 34, .56f),
    scrim = rgba(0, 0, 0, .32f),
    glass = rgba(38, 38, 43, .72f),
    glassText = rgba(38, 38, 43, .84f),
    glassSolid = rgba(32, 32, 36, .96f),
    rim1 = rgba(255, 255, 255, .42f),
    rim2 = rgba(255, 255, 255, .06f),
    rim3 = rgba(255, 255, 255, .2f),
    sheen = .15f,
    shadowWide = ShadowToken(10f, 34f, rgba(0, 0, 0, .55f)),
    shadowTight = ShadowToken(1f, 3f, rgba(0, 0, 0, .4f)),
    bevelTop = rgba(255, 255, 255, .04f),
    bevelBottom = rgba(255, 255, 255, .13f),
    bevelRimTop = rgba(255, 255, 255, .9f),
    bevelRimBottom = rgba(255, 255, 255, .62f),
    bevelInner = rgba(0, 0, 0, .34f),
)

val LightColors = AkColors(
    isDark = false,
    bg = Color(0xFFF2F2F7),
    bg2 = Color(0xFFFFFFFF),
    bg3 = Color(0xFFE5E5EA),
    t1 = Color(0xFF1D1D1F),
    t2 = Color(0xFF6E6E73),
    t3 = Color(0xFFAEAEB2),
    separator = rgba(60, 60, 67, .2f),
    fill1 = rgba(120, 120, 128, .12f),
    fill2 = rgba(120, 120, 128, .2f),
    fill3 = rgba(120, 120, 128, .1f),
    accent = Color(0xFFFF8D28),
    accentInk = Color(0xFF9A4A00),
    onAccent = Color(0xFF1D1D1F),
    accentPressed = Color(0xFFE87A1C),
    accentTint = rgba(255, 141, 40, .18f),
    red = Color(0xFFD70015),
    segment = Color(0xFFFFFFFF),
    card = rgba(255, 255, 255, .66f),
    lens = rgba(0, 0, 0, .06f),
    tabBar = rgba(252, 252, 254, .72f),
    scrim = rgba(0, 0, 0, .18f),
    glass = rgba(252, 252, 254, .72f),
    glassText = rgba(252, 252, 254, .86f),
    glassSolid = rgba(252, 252, 254, .96f),
    rim1 = rgba(255, 255, 255, .95f),
    rim2 = rgba(0, 0, 0, .08f),
    rim3 = rgba(255, 255, 255, .6f),
    sheen = .3f,
    shadowWide = ShadowToken(8f, 26f, rgba(0, 0, 0, .12f)),
    shadowTight = ShadowToken(1f, 3f, rgba(0, 0, 0, .08f)),
    bevelTop = rgba(255, 255, 255, .5f),
    bevelBottom = rgba(255, 255, 255, .9f),
    bevelRimTop = rgba(255, 255, 255, 1f),
    bevelRimBottom = rgba(0, 0, 0, .14f),
    bevelInner = rgba(0, 0, 0, .12f),
)

/** One highlight colour: translucent for drawing over a page, flat as an opaque swatch. */
@Immutable
data class Highlight(val translucent: Color, val flat: Color)

/**
 * A reading theme (F01, design-answers.md, final values). The page is
 * always solid; [engineCode] is the engine's built-in theme number.
 * Chrome over the page uses the theme's own glass tints.
 */
@Immutable
data class ReadingTheme(
    val id: String,
    val engineCode: Int,
    val isDark: Boolean,
    /** `--page` Reflowed page background. */
    val page: Color,
    /** `--pbg` PDF page view ground. */
    val pageViewGround: Color,
    /** `--ink` Book text. */
    val ink: Color,
    /** `--ink2` Secondary book text. */
    val ink2: Color,
    /** `--link` Links, always underlined. */
    val link: Color,
    /** Selection: the only orange on a page. */
    val selection: Highlight,
    val yellow: Highlight,
    val green: Highlight,
    val blue: Highlight,
    val pink: Highlight,
    /** Chrome glass over the page: regular, text-carrying, text-carrying over PDF pages. */
    val glass: Color,
    val glassText: Color,
    val glassTextDense: Color,
    /** Chrome labels. */
    val chromeT1: Color,
    val chromeT2: Color,
)

object ReadingThemes {
    val Paper = ReadingTheme(
        id = "paper", engineCode = 0, isDark = false,
        page = Color(0xFFF7F3EA), pageViewGround = Color(0xFFECE7DC),
        ink = Color(0xFF2A2620), ink2 = Color(0xFF6B6354), link = Color(0xFF9A4A00),
        selection = Highlight(Color(0x52FF8D28), Color(0xFFFAD2AC)),
        yellow = Highlight(Color(0x5CFFCC00), Color(0xFFFAE596)),
        green = Highlight(Color(0x4234C759), Color(0xFFC4E8C4)),
        blue = Highlight(Color(0x330A84FF), Color(0xFFC8DDEE)),
        pink = Highlight(Color(0x33FF375F), Color(0xFFF9CDCE)),
        glass = rgba(253, 251, 246, .7f), glassText = rgba(253, 251, 246, .74f),
        glassTextDense = rgba(253, 251, 246, .88f),
        chromeT1 = Color(0xFF2A2620), chromeT2 = Color(0xFF6B6354),
    )

    val Sepia = ReadingTheme(
        id = "sepia", engineCode = 1, isDark = false,
        page = Color(0xFFF1E4CC), pageViewGround = Color(0xFFE6D7BC),
        ink = Color(0xFF433422), ink2 = Color(0xFF6B5539), link = Color(0xFF8A4200),
        selection = Highlight(Color(0x52FF8D28), Color(0xFFF5C898)),
        yellow = Highlight(Color(0x5CFFCC00), Color(0xFFF6DB83)),
        green = Highlight(Color(0x4234C759), Color(0xFFC0DCAE)),
        blue = Highlight(Color(0x330A84FF), Color(0xFFC3D1D6)),
        pink = Highlight(Color(0x33FF375F), Color(0xFFF4C1B6)),
        glass = rgba(250, 243, 230, .7f), glassText = rgba(250, 243, 230, .74f),
        glassTextDense = rgba(250, 243, 230, .88f),
        chromeT1 = Color(0xFF3A2C1D), chromeT2 = Color(0xFF6B5539),
    )

    val Dusk = ReadingTheme(
        id = "dusk", engineCode = 2, isDark = true,
        page = Color(0xFF2A2825), pageViewGround = Color(0xFF1F1D1B),
        ink = Color(0xFFDDD3C2), ink2 = Color(0xFFA39A8B), link = Color(0xFFF0A25C),
        selection = Highlight(Color(0x5CFF9230), Color(0xFF774E29)),
        yellow = Highlight(Color(0x3DFFD60A), Color(0xFF5D521F)),
        green = Highlight(Color(0x3830D158), Color(0xFF2B4D30)),
        blue = Highlight(Color(0x42409CFF), Color(0xFF30465E)),
        pink = Highlight(Color(0x3DFF6482), Color(0xFF5D363B)),
        glass = rgba(56, 53, 49, .72f), glassText = rgba(56, 53, 49, .8f),
        glassTextDense = rgba(56, 53, 49, .9f),
        chromeT1 = Color(0xFFEDE6DA), chromeT2 = Color(0xFFBDB4A6),
    )

    val Night = ReadingTheme(
        id = "night", engineCode = 3, isDark = true,
        page = Color(0xFF000000), pageViewGround = Color(0xFF000000),
        ink = Color(0xFFB8B2A6), ink2 = Color(0xFF8A8478), link = Color(0xFFC98A4E),
        selection = Highlight(Color(0x5CFF9230), Color(0xFF5C3511)),
        yellow = Highlight(Color(0x3DFFD60A), Color(0xFF3D3302)),
        green = Highlight(Color(0x3830D158), Color(0xFF0B2E13)),
        blue = Highlight(Color(0x42409CFF), Color(0xFF112942)),
        pink = Highlight(Color(0x3DFF6482), Color(0xFF3D181F)),
        glass = rgba(28, 27, 25, .78f), glassText = rgba(28, 27, 25, .84f),
        glassTextDense = rgba(28, 27, 25, .92f),
        chromeT1 = Color(0xFFD9D2C5), chromeT2 = Color(0xFF958E81),
    )

    val all: List<ReadingTheme> = listOf(Paper, Sepia, Dusk, Night)
}
