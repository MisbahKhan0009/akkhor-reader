package dev.akkhor.reader.reader

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AaMark
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.BevelButton
import dev.akkhor.reader.design.GlassIconButton
import dev.akkhor.reader.design.GlassKind
import dev.akkhor.reader.design.ReaderIcons
import dev.akkhor.reader.design.Segment
import dev.akkhor.reader.design.SegmentedChoice
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.design.pressScale
import dev.akkhor.reader.reader.logic.HoldRepeat
import kotlinx.coroutines.delay

/** A 48 dp button inside a glass capsule; [open] while its menu or sheet is up. */
@Composable
private fun CapsuleButton(label: String, onClick: () -> Unit, open: Boolean = false, content: @Composable () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(48.dp)
            .pressScale(interaction)
            .then(if (open) Modifier.background(AkTheme.colors.segment, CircleShape) else Modifier)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun CapsuleButton(icon: ImageVector, label: String, onClick: () -> Unit, open: Boolean = false) =
    CapsuleButton(label, onClick, open) { AkIcon(icon, AkTheme.colors.t1) }

/** The top row (R02, R06): back, the title and place or the PDF's Page and Reflow switch, and the book's actions. */
@Composable
internal fun ReaderTopBar(
    title: String,
    subtitle: String,
    /** Null for books without the switch; else whether Reflow is on. */
    reflow: Boolean?,
    canReflow: Boolean,
    moreOpen: Boolean,
    onBack: () -> Unit,
    onReflow: (Boolean) -> Unit,
    onLater: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassIconButton(AkIcons.ChevronLeft, stringResource(R.string.back_to_library), onBack)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (reflow != null) {
                SegmentedChoice(
                    listOf(
                        Segment(stringResource(R.string.view_page)),
                        Segment(stringResource(R.string.view_reflow), enabled = canReflow),
                    ),
                    selected = if (reflow) 1 else 0,
                    onSelect = { onReflow(it == 1) },
                    modifier = Modifier.fillMaxWidth(),
                    height = 32.dp,
                )
            } else {
                AkText(
                    title,
                    AkTheme.type.headline.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
            }
            AkText(subtitle, AkTheme.type.footnote, color = AkTheme.colors.t2, maxLines = 1)
        }
        Row(Modifier.glass(RoundedCornerShape(24.dp))) {
            CapsuleButton(AkIcons.Search, stringResource(R.string.search_in_book), onLater)
            CapsuleButton(ReaderIcons.Bookmark, stringResource(R.string.add_bookmark), onLater)
            CapsuleButton(ReaderIcons.More, stringResource(R.string.more), onMore, open = moreOpen)
        }
    }
}

/** The bottom row (R02): the arrows on both sides of the glass bar. */
@Composable
internal fun ReaderBottomBar(
    canGoBack: Boolean,
    canGoOn: Boolean,
    words: ReaderWords,
    onTurn: (by: Int, held: Boolean) -> Boolean,
    onHold: (Boolean) -> Unit,
    onContents: () -> Unit,
    onAppearance: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HoldArrow(AkIcons.ChevronLeft, stringResource(R.string.previous_page), canGoBack, forward = false, words, { held -> onTurn(-1, held) }, onHold)
        Row(
            Modifier.weight(1f).height(60.dp).glass(RoundedCornerShape(30.dp)).padding(6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleButton(ReaderIcons.Contents, stringResource(R.string.contents), onContents)
            CapsuleButton(stringResource(R.string.appearance), onAppearance) { AaMark(AkTheme.colors.t1, 19.dp) }
            CapsuleButton(ReaderIcons.WarmLight, stringResource(R.string.warm_light), onLater)
            CapsuleButton(ReaderIcons.Share, stringResource(R.string.share), onLater)
        }
        HoldArrow(AkIcons.ChevronRight, stringResource(R.string.next_page), canGoOn, forward = true, words, { held -> onTurn(1, held) }, onHold)
    }
}

/**
 * A page arrow (R09): it turns on touch down, then repeats from 400 ms,
 * faster and faster. [turn] says whether a page moved; a page that is
 * still being drawn is not counted. A tick every ten pages.
 */
@Composable
private fun HoldArrow(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    forward: Boolean,
    words: ReaderWords,
    turn: (held: Boolean) -> Boolean,
    onHold: (Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val go by rememberUpdatedState(turn)
    val holding by rememberUpdatedState(onHold)
    val can by rememberUpdatedState(enabled)
    var down by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    var turned by remember { mutableIntStateOf(0) }
    var lastTouch by remember { mutableLongStateOf(0L) }

    LaunchedEffect(down) {
        if (!down) return@LaunchedEffect
        val began = SystemClock.uptimeMillis()
        try {
            while (true) {
                delay(HoldRepeat.waitMs(SystemClock.uptimeMillis() - began))
                if (!can) break
                if (!held) {
                    held = true
                    holding(true)
                }
                if (go(true)) {
                    turned++
                    if (turned % 10 == 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
        } finally {
            if (held) holding(false)
            held = false
        }
    }

    Box(contentAlignment = Alignment.TopCenter) {
        BevelButton(
            icon,
            label,
            // A finger has already turned the page on touch down; this is for TalkBack and keyboards.
            onClick = { if (SystemClock.uptimeMillis() - lastTouch > 300) go(false) },
            modifier = Modifier
                .graphicsLayer {
                    alpha = if (enabled) 1f else 0.38f
                    // Without a layer of its own, whose edge would cut the button's shadow to a square.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .semantics { if (!enabled) disabled() }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        lastTouch = SystemClock.uptimeMillis()
                        if (can) {
                            turned = if (go(false)) 1 else 0
                            down = true
                        }
                        try {
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                lastTouch = SystemClock.uptimeMillis()
                            } while (event.changes.any { it.pressed })
                        } finally {
                            down = false
                        }
                    }
                },
            held = held,
            interaction = interaction,
        )
        if (held && turned > 1) {
            AkText(
                words.of(R.string.pages_turned, words.number(turned)),
                AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                Modifier
                    .above(left = forward)
                    .glass(RoundedCornerShape(16.dp), GlassKind.TextCarrying)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                maxLines = 1,
            )
        }
    }
}

/** Laid out above its place without taking room or being squeezed; [left] of the middle, or right of it. */
private fun Modifier.above(left: Boolean): Modifier = layout { measurable, _ ->
    val p = measurable.measure(Constraints())
    val x = if (left) 12.dp.roundToPx() - p.width else -12.dp.roundToPx()
    layout(0, 0) { p.place(x, -p.height - 8.dp.roundToPx()) }
}

/** The page bubble beside the side bar (R03, R09). */
@Composable
internal fun PlaceBubble(place: String, chapter: String?, modifier: Modifier = Modifier) {
    Column(modifier.glass(RoundedCornerShape(22.dp), GlassKind.TextCarrying).padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 10.dp)) {
        AkText(place, AkTheme.type.headline, maxLines = 1)
        if (!chapter.isNullOrEmpty()) AkText(chapter, AkTheme.type.footnote, Modifier.widthIn(max = 200.dp), color = AkTheme.colors.t2, maxLines = 1)
    }
}

/** A small glass capsule: a message, or a button when [onClick] is given. */
@Composable
internal fun GlassPill(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val press = if (onClick == null) {
        Modifier
    } else {
        Modifier.clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
    }
    Box(
        modifier
            .heightIn(min = 44.dp)
            .pressScale(interaction)
            .glass(RoundedCornerShape(22.dp), GlassKind.TextCarrying)
            .then(press)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        AkText(text, AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
    }
}
