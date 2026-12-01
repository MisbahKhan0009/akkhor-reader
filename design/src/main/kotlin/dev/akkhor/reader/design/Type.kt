package dev.akkhor.reader.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * The type ladder of board F01. English uses Inter with tracking -0.022em
 * on titles and -0.012em on body; Bangla and Hindi are one step larger,
 * line height about 1.45 and no letter spacing.
 *
 * TODO(A2): bundle Inter, Noto Sans Bengali and Noto Sans Devanagari as
 * font resources and use them here. Until then the system sans-serif
 * stands in for all three.
 */
@Immutable
data class AkType(
    /** 34/41 bold: Library, Archive. */
    val largeTitle: TextStyle,
    /** 28/34 bold. */
    val title1: TextStyle,
    /** 22/28 bold. */
    val title2: TextStyle,
    /** 20/25 semibold. */
    val title3: TextStyle,
    /** 17/22 semibold. */
    val headline: TextStyle,
    /** 17/22 regular. */
    val body: TextStyle,
    /** 16/21. */
    val callout: TextStyle,
    /** 15/20. */
    val subhead: TextStyle,
    /** 13/18, no tracking. */
    val footnote: TextStyle,
    /** 12/16, no tracking. 12 sp is the floor (13 for Indic). */
    val caption: TextStyle,
    /** Tab labels: 12/14 semibold (13/17 medium for Indic). */
    val tabLabel: TextStyle,
)

private val UiFamily: FontFamily = FontFamily.SansSerif

private fun style(size: Int, line: Int, weight: FontWeight, tracking: TextUnit) = TextStyle(
    fontFamily = UiFamily,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = weight,
    letterSpacing = tracking,
)

private val TitleTracking = (-0.022).em
private val BodyTracking = (-0.012).em
private val NoTracking = 0.em

/** The English interface. */
val EnglishType = AkType(
    largeTitle = style(34, 41, FontWeight.Bold, TitleTracking),
    title1 = style(28, 34, FontWeight.Bold, TitleTracking),
    title2 = style(22, 28, FontWeight.Bold, TitleTracking),
    title3 = style(20, 25, FontWeight.SemiBold, TitleTracking),
    headline = style(17, 22, FontWeight.SemiBold, BodyTracking),
    body = style(17, 22, FontWeight.Normal, BodyTracking),
    callout = style(16, 21, FontWeight.Normal, BodyTracking),
    subhead = style(15, 20, FontWeight.Normal, BodyTracking),
    footnote = style(13, 18, FontWeight.Normal, NoTracking),
    caption = style(12, 16, FontWeight.Normal, NoTracking),
    tabLabel = style(12, 14, FontWeight.SemiBold, NoTracking),
)

/** The Bangla and Hindi interface: one step larger, taller lines, no tracking. */
val IndicType = AkType(
    largeTitle = style(36, 52, FontWeight.Bold, NoTracking),
    title1 = style(30, 44, FontWeight.Bold, NoTracking),
    title2 = style(24, 35, FontWeight.Bold, NoTracking),
    title3 = style(21, 30, FontWeight.SemiBold, NoTracking),
    headline = style(18, 26, FontWeight.SemiBold, NoTracking),
    body = style(18, 26, FontWeight.Normal, NoTracking),
    callout = style(17, 25, FontWeight.Normal, NoTracking),
    subhead = style(16, 23, FontWeight.Normal, NoTracking),
    footnote = style(14, 20, FontWeight.Normal, NoTracking),
    caption = style(13, 19, FontWeight.Normal, NoTracking),
    tabLabel = style(13, 17, FontWeight.Medium, NoTracking),
)
