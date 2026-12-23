package dev.akkhor.reader.reader

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkColors
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassKind
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.reader.logic.Chapter
import dev.akkhor.reader.reader.logic.Chapters

/** The bar's ends above the first and under the last point, in dp. */
internal const val BAR_END = 16f

/**
 * The side bar (R02, R03): the read part in orange, a knot per chapter
 * (ticks when they are close), and the thumb. Dragging widens it to 64
 * dp and names the chapters near the finger; [onScrub] gets the place
 * under the finger, [onRelease] the place to go to, and the chapter when
 * the finger stopped on its knot.
 */
@Composable
internal fun SideBar(
    chapters: Chapters,
    progress: Double,
    scrub: Double?,
    label: String,
    spoken: String,
    onScrub: (Double) -> Unit,
    onRelease: (Double, Chapter?) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AkTheme.colors
    val dragging = scrub != null
    val wide by animateDpAsState(if (dragging) 64.dp else 32.dp, if (LocalReduceMotion.current) snap() else AkSprings.Lens.spec(), label = "bar")
    val haptics = LocalHapticFeedback.current
    val move by rememberUpdatedState(onScrub)
    val release by rememberUpdatedState(onRelease)
    val cancel by rememberUpdatedState(onCancel)
    val measurer = rememberTextMeasurer()
    val small = AkTheme.type.caption.copy(fontWeight = FontWeight.SemiBold)
    val shown = scrub ?: progress

    Box(
        modifier
            .width(wide)
            .fillMaxHeight()
            .glass(RoundedCornerShape(16.dp), GlassKind.TextCarrying)
            .semantics {
                contentDescription = label
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(progress.toFloat(), 0f..1f)
                setProgress { v ->
                    release(v.toDouble(), null)
                    true
                }
            }
            .pointerInput(chapters) {
                val end = BAR_END.dp.toPx()
                fun at(y: Float): Double = ((y - end) / (size.height - 2 * end)).coerceIn(0f, 1f).toDouble()
                val dense = chapters.isDense((size.height - 2 * end) / density)
                val reach = 5.dp.toPx() / (size.height - 2 * end)
                fun snap(p: Double): Chapter? = if (dense) null else chapters.snap(p, reach.toDouble())
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var p = at(down.position.y)
                    var knot = chapters.knotAt(p)
                    move(snap(p)?.progress ?: p)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancel()
                            break
                        }
                        change.consume()
                        if (!change.pressed) {
                            val on = snap(p)
                            release(on?.progress ?: p, on)
                            break
                        }
                        p = at(change.position.y)
                        move(snap(p)?.progress ?: p)
                        val now = chapters.knotAt(p)
                        if (now != knot) {
                            knot = now
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                }
            },
    ) {
        Box(Modifier.fillMaxSize().drawBehind { bar(c, chapters, shown, dragging, measurer, small) })
    }
}

private fun DrawScope.bar(c: AkColors, chapters: Chapters, progress: Double, dragging: Boolean, measurer: TextMeasurer, style: TextStyle) {
    val x = size.width - 16.dp.toPx()
    val top = BAR_END.dp.toPx()
    val height = size.height - 2 * top
    val thumb = top + height * progress.toFloat()
    val track = 3.dp.toPx()
    val round = CornerRadius(track / 2)
    drawRoundRect(c.fill2, Offset(x - track / 2, top), Size(track, height), round)
    drawRoundRect(c.accent, Offset(x - track / 2, top), Size(track, thumb - top), round)

    val dense = chapters.isDense(height / density)
    for (k in chapters.knots) {
        val y = top + height * k.progress.toFloat()
        val read = k.progress <= progress
        when {
            dense -> drawRoundRect(
                if (read) c.t1 else c.t2,
                Offset(x - 4.dp.toPx(), y - 0.75.dp.toPx()),
                Size(8.dp.toPx(), 1.5.dp.toPx()),
                CornerRadius(0.75.dp.toPx()),
            )
            read -> drawCircle(c.t1, 3.5.dp.toPx(), Offset(x, y))
            else -> {
                drawCircle(c.glassSolid, 3.5.dp.toPx(), Offset(x, y))
                drawCircle(c.t2, 2.75.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
            }
        }
    }
    if (dragging) names(c, chapters, progress, x, thumb, height, measurer, style)

    val fill = if (c.isDark) c.t1 else Color.White
    if (dragging) {
        val w = 30.dp.toPx()
        val h = 40.dp.toPx()
        val at = Offset(x - w / 2, thumb - h / 2)
        drawRoundRect(fill.copy(alpha = 0.16f), at, Size(w, h), CornerRadius(w / 2))
        drawRoundRect(c.t1.copy(alpha = 0.5f), at, Size(w, h), CornerRadius(w / 2), style = Stroke(1.dp.toPx()))
    } else {
        drawCircle(Color.Black.copy(alpha = 0.18f), 11.5.dp.toPx(), Offset(x, thumb + 1.dp.toPx()))
        drawCircle(fill, 11.dp.toPx(), Offset(x, thumb))
    }
}

/** The numbers of the chapters around the finger, 17 dp apart so they stay readable where the knots are too close (R03). */
private fun DrawScope.names(c: AkColors, chapters: Chapters, progress: Double, x: Float, thumb: Float, height: Float, measurer: TextMeasurer, style: TextStyle) {
    val now = chapters.knotAt(progress)
    val step = 17.dp.toPx()
    val natural = if (chapters.knots.size > 1) height / chapters.knots.size else height
    for (i in (now - 5).coerceAtLeast(0)..(now + 5).coerceAtMost(chapters.knots.size - 1)) {
        val text = Chapters.shortLabel(chapters.knots[i].title) ?: continue
        // Where the knots leave room the number stands beside its own knot.
        val y = if (natural >= step) BAR_END.dp.toPx() + height * chapters.knots[i].progress.toFloat() else thumb + (i - now) * step
        if (y < 8.dp.toPx() || y > size.height - 8.dp.toPx()) continue
        val laid = measurer.measure(text, style.copy(color = if (i == now) c.t1 else c.t2), maxLines = 1)
        drawText(laid, topLeft = Offset(x - 18.dp.toPx() - laid.size.width, y - laid.size.height / 2f))
    }
}
