package dev.akkhor.reader.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * The interface colours over a page of [theme] (F01, F02): glass tinted
 * toward the page, warm rims on the light themes, chrome labels from the
 * theme. [dense] is the heavier tint used over PDF pages.
 */
fun readerColors(theme: ReadingTheme, dense: Boolean = false): AkColors {
    val base = if (theme.isDark) DarkColors else LightColors
    val text = if (dense) theme.glassTextDense else theme.glassText
    val c = base.copy(
        bg = theme.page,
        t1 = theme.chromeT1,
        t2 = theme.chromeT2,
        glass = theme.glass,
        glassText = text,
        // The same tint as if it lay on the page, for phones without blur.
        glassSolid = theme.glassTextDense.compositeOver(theme.page),
    )
    if (theme.isDark) return c
    val edge = if (theme.id == ReadingThemes.Sepia.id) intArrayOf(74, 52, 20) else intArrayOf(60, 40, 10)
    fun warm(alpha: Float) = rgba(edge[0], edge[1], edge[2], alpha)
    val light = c.copy(
        rim1 = Color.White,
        rim2 = warm(0.17f),
        rim3 = Color.White.copy(alpha = 0.8f),
        sheen = 0.36f,
        shadowWide = ShadowToken(10f, 30f, warm(0.17f)),
        shadowTight = ShadowToken(1f, 3f, warm(0.12f)),
        separator = warm(0.18f),
    )
    if (theme.id != ReadingThemes.Sepia.id) return light
    return light.copy(
        fill1 = rgba(120, 90, 50, 0.14f),
        fill2 = rgba(120, 90, 50, 0.24f),
        fill3 = rgba(120, 90, 50, 0.1f),
        segment = Color(0xFFFBF6EC),
    )
}

/** [content] in the colours of [theme], whatever the phone's light or dark. */
@Composable
fun ReaderTheme(theme: ReadingTheme, dense: Boolean = false, content: @Composable () -> Unit) {
    val colors = remember(theme, dense) { readerColors(theme, dense) }
    CompositionLocalProvider(LocalAkColors provides colors, content = content)
}
