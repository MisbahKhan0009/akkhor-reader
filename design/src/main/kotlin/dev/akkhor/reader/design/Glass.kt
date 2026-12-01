package dev.akkhor.reader.design

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Akkhor Glass (board F02). Every screen has one opaque backdrop marked
 * with [GlassBackdrop]; glass surfaces over it blur that backdrop with
 * Haze. Never a blur per card, never glass under book text, and the blur
 * radius never animates.
 */

/** Whether glass may blur. False draws the opaque twin ([AkColors.glassSolid]). */
val LocalGlassBlur = staticCompositionLocalOf { false }

/** The screen's one backdrop; null outside a [GlassBackdrop]. */
val LocalGlassBackdrop = staticCompositionLocalOf<HazeState?> { null }

/** Blur radius of every glass surface (F02: CSS blur 28). */
private val GlassBlur = 28.dp

/** Bevel buttons blur a little less (F03: CSS blur 22). */
private val BevelBlur = 22.dp

/**
 * Real blur needs Android 12 (RenderEffect) and is off in Battery saver
 * and on low-RAM phones (F02, Fallbacks). The in-app Reduce transparency
 * switch joins this in A6.
 */
@Composable
fun rememberGlassBlurAllowed(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }
    var saver by remember(context) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                saver = power?.isPowerSaveMode == true
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return !saver && !lowRam
}

/**
 * The opaque backdrop of one screen: [content] is drawn on [background]
 * and every [glass] surface inside reads it.
 */
@Composable
fun GlassBackdrop(
    modifier: Modifier = Modifier,
    background: Color = AkTheme.colors.bg,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val state = rememberHazeState()
    CompositionLocalProvider(LocalGlassBackdrop provides state) {
        Box(modifier) {
            // The source is a sibling of the glass, never its parent.
            Box(Modifier.fillMaxSize().background(background).hazeSource(state)) { content() }
            overlay()
        }
    }
}

/** The kinds of glass of F02. */
enum class GlassKind {
    /** Bars and buttons: `--gbg`. */
    Regular,

    /** Menus, sheets, toasts: `--gtx`, more tint so text stays readable. */
    TextCarrying,

    /** The tab bar: `--tabbg`. */
    TabBar,
}

/**
 * A glass surface in [shape]: the blurred backdrop under a tint, a rim
 * light and a top sheen, with the glass shadow. Falls back to the opaque
 * twin when blur is off or there is no backdrop.
 *
 * Glass that is itself part of the backdrop (a group of rows on a
 * scrolling screen) passes [floating] false: it is drawn as tint, rim and
 * sheen over the opaque ground, which is what a blur of it would show,
 * and it casts no shadow.
 */
@Composable
fun Modifier.glass(shape: Shape, kind: GlassKind = GlassKind.Regular, floating: Boolean = true): Modifier {
    val c = AkTheme.colors
    val tint = when (kind) {
        GlassKind.Regular -> c.glass
        GlassKind.TextCarrying -> c.glassText
        GlassKind.TabBar -> c.tabBar
    }
    val backdrop = LocalGlassBackdrop.current
    val blur = LocalGlassBlur.current && backdrop != null
    val style = remember(tint, c.bg) {
        HazeBlurStyle {
            blurRadius(GlassBlur)
            backgroundColor(c.bg)
            colorEffects(listOf(HazeColorEffect.tint(tint)))
            noiseFactor(0f)
        }
    }
    if (!floating) {
        return this
            .clip(shape)
            .background(if (LocalGlassBlur.current) tint else c.glassSolid)
            .background(sheenBrush(c.sheen))
            .border(1.dp, rimBrush(c), shape)
    }
    return this
        .dropShadow(shape, Shadow(radius = c.shadowWide.blur.dp, color = c.shadowWide.color, offset = DpOffset(0.dp, c.shadowWide.offsetY.dp)))
        .dropShadow(shape, Shadow(radius = c.shadowTight.blur.dp, color = c.shadowTight.color, offset = DpOffset(0.dp, c.shadowTight.offsetY.dp)))
        .clip(shape)
        .then(
            if (blur && backdrop != null) {
                Modifier.hazeBlur(input = HazeInput.Backdrop(backdrop), style = style)
            } else {
                Modifier.background(c.glassSolid)
            },
        )
        .background(sheenBrush(c.sheen))
        .border(1.dp, rimBrush(c), shape)
}

/** F02 rim light: a 135 degree gradient, bright upper left, faint middle, lit lower right. */
internal fun rimBrush(c: AkColors): Brush = Brush.linearGradient(
    0f to c.rim1,
    0.45f to c.rim2,
    1f to c.rim3,
    start = Offset.Zero,
    end = Offset.Infinite,
)

/** F02 sheen: white at [strength] on top, a fifth of it by 34%, gone by 62% of the height. */
internal fun sheenBrush(strength: Float): Brush = Brush.verticalGradient(
    0f to Color.White.copy(alpha = strength),
    0.34f to Color.White.copy(alpha = strength * 0.2f),
    0.62f to Color.Transparent,
)

/** Bevel buttons (F03 `.bv`): their own blur over the backdrop, then the bevel face. */
@Composable
internal fun Modifier.bevelBackdrop(shape: Shape): Modifier {
    val c = AkTheme.colors
    val backdrop = LocalGlassBackdrop.current
    val blur = LocalGlassBlur.current && backdrop != null
    val style = remember(c.bg) {
        HazeBlurStyle {
            blurRadius(BevelBlur)
            backgroundColor(c.bg)
            noiseFactor(0f)
        }
    }
    return this.clip(shape).then(
        if (blur && backdrop != null) {
            Modifier.hazeBlur(input = HazeInput.Backdrop(backdrop), style = style)
        } else {
            Modifier.background(c.glassSolid)
        },
    )
}
