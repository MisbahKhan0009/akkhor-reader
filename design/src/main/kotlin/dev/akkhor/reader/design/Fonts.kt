package dev.akkhor.reader.design

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * The interface fonts (F01), bundled: Inter for English, Noto Sans
 * Bengali for Bangla, Noto Sans Devanagari for Hindi. Inter has the four
 * weights the ladder uses; the Noto fonts have 400, 600 and 700, and a
 * Medium request gets the SemiBold: their Regular looks thin and pale at
 * the size of a tab label, and a Medium file would add about 0.16 MB to
 * the APK. All three are under the SIL Open Font
 * License 1.1 (design/fonts/). They come from the npm packages
 * @expo-google-fonts/inter 0.4.2, noto-sans-bengali 0.4.4 and
 * noto-sans-devanagari 0.4.2, subset with fontTools: Inter keeps Latin-1
 * and common punctuation, the Noto fonts keep every glyph and shaping
 * feature; hinting is dropped and the licence names are kept. Text in
 * another script falls back to the phone's fonts.
 */
object AkFonts {
    val Inter = FontFamily(
        Font(R.font.inter_400regular, FontWeight.Normal),
        Font(R.font.inter_500medium, FontWeight.Medium),
        Font(R.font.inter_600semibold, FontWeight.SemiBold),
        Font(R.font.inter_700bold, FontWeight.Bold),
    )

    val Bengali = FontFamily(
        Font(R.font.noto_sans_bengali_400regular, FontWeight.Normal),
        Font(R.font.noto_sans_bengali_600semibold, FontWeight.Medium),
        Font(R.font.noto_sans_bengali_600semibold, FontWeight.SemiBold),
        Font(R.font.noto_sans_bengali_700bold, FontWeight.Bold),
    )

    val Devanagari = FontFamily(
        Font(R.font.noto_sans_devanagari_400regular, FontWeight.Normal),
        Font(R.font.noto_sans_devanagari_600semibold, FontWeight.Medium),
        Font(R.font.noto_sans_devanagari_600semibold, FontWeight.SemiBold),
        Font(R.font.noto_sans_devanagari_700bold, FontWeight.Bold),
    )
}
