package dev.akkhor.reader.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalAkColors = staticCompositionLocalOf { DarkColors }
val LocalAkType = staticCompositionLocalOf { EnglishType }

/** Access to the current tokens: `AkTheme.colors.t1`, `AkTheme.type.body`. */
object AkTheme {
    val colors: AkColors
        @Composable @ReadOnlyComposable
        get() = LocalAkColors.current

    val type: AkType
        @Composable @ReadOnlyComposable
        get() = LocalAkType.current
}

/**
 * Akkhor Glass. Dark or light follows the phone unless [dark] says
 * otherwise; [indic] switches to the Bangla and Hindi type ladder, and
 * [language] ("bn" or "hi") picks its font.
 * [glassBlur] turns real blur on or off (see [rememberGlassBlurAllowed]).
 */
@Composable
fun AkTheme(
    dark: Boolean = isSystemInDarkTheme(),
    indic: Boolean = false,
    language: String? = null,
    glassBlur: Boolean = rememberGlassBlurAllowed(),
    reduceMotion: Boolean = rememberSystemReduceMotion(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalAkColors provides if (dark) DarkColors else LightColors,
        LocalAkType provides when {
            language == "hi" -> DevanagariType
            language == "bn" -> BengaliType
            indic -> IndicType
            else -> EnglishType
        },
        LocalGlassBlur provides glassBlur,
        LocalReduceMotion provides reduceMotion,
        content = content,
    )
}
