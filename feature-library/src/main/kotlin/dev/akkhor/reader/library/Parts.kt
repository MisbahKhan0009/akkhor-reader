package dev.akkhor.reader.library

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.pressScale
import kotlinx.coroutines.flow.first

/** The Library's own icons, from the L04, L05, L10 and L11 boards, on the F04 grid and stroke. */
internal object LibraryIcons {
    val Share by lazy { icon("share", "M6 11H5v10h14V11h-1", "M12 15V3M8 7l4-4 4 4") }
    val Info by lazy { icon("info", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", "M12 11v5.5M12 7.8v.1") }
    val Select by lazy { icon("select", "M8.5 4.5h7a4 4 0 0 1 4 4v7a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-7a4 4 0 0 1 4-4z", "M8.5 12.2l2.4 2.4 4.6-5") }
    val ShowInFolder by lazy { icon("show-in-folder", "M14 4.5h5.5V10M19.5 4.5L11 13M17 13.5v4A2 2 0 0 1 15 19.5H6.5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2h4") }
    val File by lazy { icon("file", "M6.5 3.5h7l4.5 4.5v12.5h-11.5z", "M13.5 3.5V8H18") }
    val Folder by lazy { icon("folder", "M3.5 7a2 2 0 0 1 2-2h4l2 2.5h7a2 2 0 0 1 2 2V17a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z") }
    val Remove by lazy { icon("remove", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0z", "M8 12h8") }
    val Delete by lazy { icon("delete", "M4 7h16M10 11v6M14 11v6M6 7l1 13h10l1-13M9 7V4h6v3") }
    val Close by lazy { icon("close", "M6.5 6.5l11 11M17.5 6.5l-11 11") }
    val Handle by lazy { icon("handle", "M5 9h14M5 15h14") }
    val Minus by lazy { icon("minus", "M7 12h10") }

    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = AkIcons.STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }
}

/**
 * A round icon button on a plain ground. The Library is its screen's Haze
 * source, and glass never blurs its own source, so buttons here are not
 * glass. [filled] is the accent button of a sheet (Done).
 */
@Composable
internal fun RoundButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    ground: Color = AkTheme.colors.fill1,
    filled: Boolean = false,
    enabled: Boolean = true,
) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.38f)
            .pressScale(interaction)
            .clip(CircleShape)
            .background(if (filled) c.accent else ground)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AkIcon(icon, if (filled) c.onAccent else c.t1)
    }
}

/** The F03 switch, 51 x 31 dp. Only the picture: the row around it is what people tap. */
@Composable
internal fun SwitchFace(on: Boolean, modifier: Modifier = Modifier) {
    val c = AkTheme.colors
    val x by animateDpAsState(
        targetValue = if (on) 22.dp else 2.dp,
        animationSpec = if (LocalReduceMotion.current) snap() else AkSprings.Snappy.spec(),
        label = "switch",
    )
    Box(modifier.width(51.dp).height(31.dp).clip(RoundedCornerShape(16.dp)).background(if (on) c.accent else c.fill2)) {
        Box(Modifier.offset(x = x, y = 2.dp).size(27.dp).clip(CircleShape).background(Color.White))
    }
}

/**
 * The ground of a menu, sheet or bar over the books: the glass tint on a
 * solid colour. The opaque twin of glass still lets a little through, and
 * a cover's title showed between the lines of a menu.
 */
@Composable
internal fun Modifier.sheetGround(shape: Shape): Modifier {
    val c = AkTheme.colors
    return clip(shape).background(c.bg2).background(c.glassSolid)
}

/** Keeps touches between a bar's buttons from reaching the books under it. */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * A menu or sheet that grows from its control and shrinks back into it
 * (F05). [close] starts the way back and runs its action at the end.
 */
internal class Grow {
    val visible = MutableTransitionState(false).apply { targetState = true }
    internal var atEnd by mutableStateOf<(() -> Unit)?>(null)

    /** True once it is on its way out: later taps do nothing. */
    val closing: Boolean get() = atEnd != null

    fun close(atEnd: () -> Unit) {
        if (closing) return
        this.atEnd = atEnd
        visible.targetState = false
    }
}

@Composable
internal fun rememberGrow(): Grow {
    val grow = remember { Grow() }
    LaunchedEffect(grow) {
        snapshotFlow { grow.closing && grow.visible.isIdle && !grow.visible.currentState }.first { it }
        grow.atEnd?.invoke()
    }
    return grow
}

/** Grows out of [origin]; a fade in place with Reduce motion. */
@Composable
internal fun growIn(origin: TransformOrigin): EnterTransition =
    if (LocalReduceMotion.current) {
        fadeIn(AkSprings.fade(150))
    } else {
        scaleIn(AkSprings.Lens.spec(), initialScale = 0.3f, transformOrigin = origin) + fadeIn(AkSprings.fade())
    }

/** Back into [origin]; a fade in place with Reduce motion. */
@Composable
internal fun growOut(origin: TransformOrigin): ExitTransition =
    if (LocalReduceMotion.current) {
        fadeOut(AkSprings.fade(150))
    } else {
        scaleOut(AkSprings.Press.spec(), targetScale = 0.3f, transformOrigin = origin) + fadeOut(AkSprings.fade())
    }

/** The haptics of a drag (L10): a firm start and end, a tick for each place passed. */
internal enum class DragHaptic { START, TICK, END }

internal fun View.haptic(kind: DragHaptic) {
    val constant = when (kind) {
        DragHaptic.START -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.LONG_PRESS
        DragHaptic.TICK -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        DragHaptic.END -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.GESTURE_END else HapticFeedbackConstants.CLOCK_TICK
    }
    performHapticFeedback(constant)
}
