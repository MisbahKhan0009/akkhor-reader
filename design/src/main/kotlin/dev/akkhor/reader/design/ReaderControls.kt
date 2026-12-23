package dev.akkhor.reader.design

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** One choice of a [SegmentedChoice]: words, or an icon named by [label]. */
@Immutable
data class Segment(val label: String, val icon: ImageVector? = null, val enabled: Boolean = true)

/**
 * The F03 segmented control (`.seg`): a quiet track with the chosen part
 * raised; only the thumb moves (Snappy).
 */
@Composable
fun SegmentedChoice(
    segments: List<Segment>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    val c = AkTheme.colors
    val round = height / 2
    BoxWithConstraints(modifier.height(height).background(c.fill1, RoundedCornerShape(round)).padding(2.dp)) {
        val part = maxWidth / segments.size
        val x by animateDpAsState(
            part * selected.coerceIn(0, segments.size - 1),
            if (LocalReduceMotion.current) snap() else AkSprings.Snappy.spec(),
            label = "segment",
        )
        val shape = RoundedCornerShape(round - 2.dp)
        Box(
            Modifier
                .offset(x = x)
                .width(part)
                .fillMaxHeight()
                .dropShadow(shape, Shadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.12f), offset = DpOffset(0.dp, 3.dp)))
                .background(c.segment, shape),
        )
        Row(Modifier.fillMaxHeight().selectableGroup()) {
            segments.forEachIndexed { i, s ->
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .width(part)
                        .fillMaxHeight()
                        .selectable(i == selected, interaction, indication = null, role = Role.RadioButton) { onSelect(i) }
                        .then(if (s.icon != null) Modifier.semantics { contentDescription = s.label } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = if (s.enabled) c.t1 else c.t1.copy(alpha = 0.38f)
                    if (s.icon != null) {
                        AkIcon(s.icon, tint, size = 20.dp)
                    } else {
                        AkText(s.label, AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The F03 switch (`.sw`), 51 x 31 dp. Put it in a row that is itself toggleable, or give [label]. */
@Composable
fun SwitchKnob(checked: Boolean, modifier: Modifier = Modifier, label: String? = null, onChange: ((Boolean) -> Unit)? = null) {
    val c = AkTheme.colors
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, if (LocalReduceMotion.current) snap() else AkSprings.Snappy.spec(), label = "knob")
    val interaction = remember { MutableInteractionSource() }
    val toggle = if (onChange == null) {
        Modifier
    } else {
        Modifier
            .toggleable(checked, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
            .semantics { if (label != null) contentDescription = label }
    }
    Box(modifier.then(toggle).size(51.dp, 31.dp).background(if (checked) c.accent else c.fill2, CircleShape)) {
        Box(
            Modifier
                .offset(x = x, y = 2.dp)
                .size(27.dp)
                .dropShadow(CircleShape, Shadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.15f), offset = DpOffset(0.dp, 3.dp)))
                .background(Color.White, CircleShape),
        )
    }
}

/**
 * The F03 slider (`.sl`) over whole numbers from [min] to [max]. It
 * reports every step while it is dragged; [spoken] is its value in words.
 */
@Composable
fun StepSlider(
    value: Int,
    min: Int,
    max: Int,
    label: String,
    spoken: String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AkTheme.colors
    val change by rememberUpdatedState(onChange)
    val now by rememberUpdatedState(value)
    val part by animateFloatAsState(
        (value - min).toFloat() / (max - min),
        if (LocalReduceMotion.current) snap() else AkSprings.Snappy.spec(),
        label = "slider",
    )
    BoxWithConstraints(
        modifier
            .height(48.dp)
            .semantics {
                contentDescription = label
                stateDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), min.toFloat()..max.toFloat(), max - min - 1)
                setProgress { v ->
                    change(v.roundToInt().coerceIn(min, max))
                    true
                }
            }
            .pointerInput(min, max) {
                fun at(x: Float) = (min + (x / size.width).coerceIn(0f, 1f) * (max - min)).roundToInt()
                detectTapGestures { o -> at(o.x).let { if (it != now) change(it) } }
            }
            .pointerInput(min, max) {
                fun at(x: Float) = (min + (x / size.width).coerceIn(0f, 1f) * (max - min)).roundToInt()
                detectHorizontalDragGestures { p, _ ->
                    p.consume()
                    at(p.position.x).let { if (it != now) change(it) }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(c.fill2, RoundedCornerShape(3.dp)))
        Box(Modifier.width(maxWidth * part.coerceIn(0f, 1f)).height(6.dp).background(c.accent, RoundedCornerShape(3.dp)))
        val thumb = 38.dp
        Box(
            Modifier
                .offset(x = maxWidth * part.coerceIn(0f, 1f) - thumb / 2)
                .size(thumb, 24.dp)
                .dropShadow(RoundedCornerShape(12.dp), Shadow(radius = 6.dp, color = Color.Black.copy(alpha = 0.22f), offset = DpOffset(0.dp, 2.dp)))
                .background(Color.White, RoundedCornerShape(12.dp)),
        )
    }
}

/** The "Aa" of the Appearance button and the theme swatches; the size does not follow the font scale. */
@Composable
fun AaMark(color: Color, size: Dp, modifier: Modifier = Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    AkText(
        "Aa",
        androidx.compose.ui.text.TextStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value / density.fontScale).sp,
        ),
        modifier,
        color = color,
        maxLines = 1,
    )
}
