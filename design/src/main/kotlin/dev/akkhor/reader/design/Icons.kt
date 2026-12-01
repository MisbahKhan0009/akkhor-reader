package dev.akkhor.reader.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's icons (board F04), drawn in code from the boards' SVG paths:
 * a 24 unit grid, 1.9 strokes, round caps and joins, no fill. Tinted when
 * drawn, so one vector serves every colour. Animated icons come in A2.
 */
object AkIcons {
    val Library: ImageVector by lazy {
        icon("library", "M4 4h4v16H4zM10 4h4v16h-4z", "M15.6 5.6l3.8-1 3.2 14.6-3.8 1z")
    }

    val Archive: ImageVector by lazy {
        icon(
            "archive",
            rect(3.5f, 4.5f, 17f, 4.5f, 1.5f),
            "M5 9v9.5A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5V9",
            "M10 13h4",
        )
    }

    val Notes: ImageVector by lazy {
        icon("notes", "M4 20h4L19 9a2.1 2.1 0 0 0-3-3L5 17z", "M14 20h6")
    }

    val Settings: ImageVector by lazy {
        icon("settings", "M4 7h9", "M17 7h3", circle(15f, 7f, 2f), "M4 17h3", "M11 17h9", circle(9f, 17f, 2f))
    }

    val Search: ImageVector by lazy { icon("search", circle(11f, 11f, 6.5f), "m16 16 4 4") }

    val Plus: ImageVector by lazy { icon("plus", "M12 5v14M5 12h14") }

    val Check: ImageVector by lazy { icon("check", "M5 12.5l4.5 4.5L19 7.5") }

    val ChevronLeft: ImageVector by lazy { icon("chevron-left", "M15 5l-7 7 7 7") }

    val ChevronRight: ImageVector by lazy { icon("chevron-right", "M9 5l7 7-7 7") }

    /** The stroke width of every icon (F04). */
    const val STROKE = 1.9f

    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    /** An SVG circle as path data. */
    internal fun circle(cx: Float, cy: Float, r: Float): String =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    /** An SVG rect with corner radius [rx] as path data. */
    internal fun rect(x: Float, y: Float, w: Float, h: Float, rx: Float): String =
        "M${x + rx} ${y}h${w - 2 * rx}a$rx $rx 0 0 1 $rx ${rx}v${h - 2 * rx}a$rx $rx 0 0 1 ${-rx} ${rx}" +
            "h${-(w - 2 * rx)}a$rx $rx 0 0 1 ${-rx} ${-rx}v${-(h - 2 * rx)}a$rx $rx 0 0 1 $rx ${-rx}z"
}

/** Draws [icon] at [size] in [tint]. With a [contentDescription] TalkBack reads it; without, it is decoration. */
@Composable
fun AkIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    contentDescription: String? = null,
) {
    Image(
        painter = rememberVectorPainter(icon),
        contentDescription = null,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier
            .size(size)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier),
    )
}
