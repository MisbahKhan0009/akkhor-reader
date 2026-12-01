package dev.akkhor.reader.design

import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** One of the six spring tokens of board F05 (mass 1). */
@Immutable
data class SpringToken(
    val dampingRatio: Float,
    val stiffness: Float,
    /** How long it takes to settle, for reference and tests. */
    val settleMillis: Int,
) {
    fun <T> spec(visibilityThreshold: T? = null): FiniteAnimationSpec<T> =
        spring(dampingRatio = dampingRatio, stiffness = stiffness, visibilityThreshold = visibilityThreshold)
}

/**
 * The only springs in the app (F05). Everything moves on these and can be
 * interrupted; tweens are only for opacity (200 ms) and real progress.
 */
object AkSprings {
    /** Press scale 0.96 on every button, card and row, and release. No overshoot. */
    val Press = SpringToken(dampingRatio = 1.0f, stiffness = 1500f, settleMillis = 220)

    /** Switch knob, segmented thumb, chips, page slide. 1% overshoot. */
    val Snappy = SpringToken(dampingRatio = 0.82f, stiffness = 800f, settleMillis = 290)

    /** Tab lens, slider and scrubber lens, menus, toasts, icon pops. 5% overshoot. */
    val Lens = SpringToken(dampingRatio = 0.68f, stiffness = 500f, settleMillis = 430)

    /** Sheets up and down, drag release, side bar bubble. */
    val Sheet = SpringToken(dampingRatio = 0.86f, stiffness = 380f, settleMillis = 410)

    /** Card to reader shared element, cover to details. */
    val Hero = SpringToken(dampingRatio = 0.88f, stiffness = 220f, settleMillis = 520)

    /** Side bar and chrome reveal, ambient cover colour change. No overshoot. */
    val Gentle = SpringToken(dampingRatio = 1.0f, stiffness = 200f, settleMillis = 600)

    val all: List<SpringToken> = listOf(Press, Snappy, Lens, Sheet, Hero, Gentle)

    /** Opacity changes: 200 ms ease-out (150 ms where Reduce motion swaps a move for a fade). */
    fun <T> fade(millis: Int = 200): FiniteAnimationSpec<T> = tween(durationMillis = millis, easing = LinearOutSlowInEasing)
}

/**
 * True when moves should become fades: Android's Remove animations
 * (animator duration scale 0) or, later, the in-app Reduce motion switch.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/** Whether the phone has animations turned off. */
@Composable
fun rememberSystemReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** The token's spring, or a short fade when motion is reduced. */
@Composable
fun <T> SpringToken.specOrFade(): FiniteAnimationSpec<T> =
    if (LocalReduceMotion.current) AkSprings.fade(150) else spec()
