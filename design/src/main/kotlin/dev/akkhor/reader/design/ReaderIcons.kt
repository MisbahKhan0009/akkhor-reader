package dev.akkhor.reader.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The reader's icons (F04, and the drawings of the R, S and X boards),
 * like [AkIcons]: 24 units, 1.9 strokes, round ends. Dots are filled.
 */
object ReaderIcons {
    val Contents: ImageVector by lazy {
        icon("contents", listOf("M9 6h11", "M9 12h11", "M9 18h11"), listOf(dot(4.5f, 6f, 1.1f), dot(4.5f, 12f, 1.1f), dot(4.5f, 18f, 1.1f)))
    }

    val WarmLight: ImageVector by lazy {
        icon(
            "warm-light",
            listOf(
                "M12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4",
                dot(12f, 12f, 4.5f),
            ),
        )
    }

    val Share: ImageVector by lazy { icon("share", listOf("M6 11H5v10h14V11h-1", "M12 15V3M8 7l4-4 4 4")) }

    val Bookmark: ImageVector by lazy { icon("bookmark", listOf("M6.5 3.5h11v17l-5.5-3.8-5.5 3.8z")) }

    val More: ImageVector by lazy {
        icon("more", emptyList(), listOf(dot(5f, 12f, 1.9f), dot(12f, 12f, 1.9f), dot(19f, 12f, 1.9f)))
    }

    val Close: ImageVector by lazy { icon("close", listOf("M6.5 6.5l11 11M17.5 6.5l-11 11")) }

    val Info: ImageVector by lazy { icon("info", listOf(dot(12f, 12f, 8.5f), "M12 11v5.5M12 7.8v.1")) }

    val PageNumber: ImageVector by lazy { icon("page-number", listOf("M9.5 4 8 20M16 4l-1.5 16M4.5 9h15M4 15h15")) }

    val RotationLock: ImageVector by lazy {
        icon(
            "rotation-lock",
            listOf(
                AkIcons.rect(7f, 3.5f, 10f, 17f, 2.5f),
                "M10.5 17.5h3",
                "M3.5 9.5a8.6 8.6 0 0 1 2.2-4.4M20.5 14.5a8.6 8.6 0 0 1-2.2 4.4",
                "M5.7 5.1V7.6M18.3 18.9v-2.5",
            ),
        )
    }

    val Reflow: ImageVector by lazy {
        icon("reflow", listOf(AkIcons.rect(4.5f, 3.5f, 15f, 17f, 2.5f), "M8 8h8", "M8 12h8", "M8 16h5"))
    }

    val Folder: ImageVector by lazy {
        icon(
            "folder",
            listOf(
                "M3.5 17V6.5A1.5 1.5 0 0 1 5 5h4.2l2 2.5H19a1.5 1.5 0 0 1 1.5 1.5v1.5",
                "M3.5 10.5h17V18a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18z",
            ),
        )
    }

    val FreshCopy: ImageVector by lazy { icon("fresh-copy", listOf("M12 4v11M7.5 10.5 12 15l4.5-4.5M5 20h14")) }

    val Lock: ImageVector by lazy {
        icon("lock", listOf(AkIcons.rect(5f, 10.5f, 14f, 10f, 2.5f), "M8.5 10.5V8a3.5 3.5 0 0 1 7 0v2.5"))
    }

    val Eye: ImageVector by lazy {
        icon("eye", listOf("M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z", dot(12f, 12f, 3f)))
    }

    val LinesTight: ImageVector by lazy { icon("lines-tight", listOf("M5 8h14", "M5 12h14", "M5 16h14")) }
    val LinesNormal: ImageVector by lazy { icon("lines-normal", listOf("M5 6.5h14", "M5 12h14", "M5 17.5h14")) }
    val LinesLoose: ImageVector by lazy { icon("lines-loose", listOf("M5 5h14", "M5 12h14", "M5 19h14")) }

    private val frame = AkIcons.rect(4f, 4f, 16f, 16f, 3f)
    val MarginsNarrow: ImageVector by lazy { icon("margins-narrow", listOf(frame, "M7 9h10M7 12h10M7 15h10")) }
    val MarginsNormal: ImageVector by lazy { icon("margins-normal", listOf(frame, "M8.5 9h7M8.5 12h7M8.5 15h7")) }
    val MarginsWide: ImageVector by lazy { icon("margins-wide", listOf(frame, "M10.5 9h3M10.5 12h3M10.5 15h3")) }

    /** The centre of the page, in the tap-zone tip (R10). */
    val TapCentre: ImageVector by lazy { icon("tap-centre", listOf(dot(12f, 12f, 3.2f), dot(12f, 12f, 7.5f))) }

    private fun dot(cx: Float, cy: Float, r: Float) = AkIcons.circle(cx, cy, r)

    private fun icon(name: String, lines: List<String>, dots: List<String> = emptyList()): ImageVector {
        val b = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (d in lines) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = AkIcons.STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        for (d in dots) b.addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
        return b.build()
    }
}
