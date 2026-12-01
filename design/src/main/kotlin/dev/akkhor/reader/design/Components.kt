package dev.akkhor.reader.design

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// --- press feedback ---------------------------------------------------------

/**
 * Scales to [pressedScale] while pressed, on the Press spring (F05); no
 * ripple, no overlay. Every button, card and row uses it.
 */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (LocalReduceMotion.current) snap() else AkSprings.Press.spec(),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

// --- text --------------------------------------------------------------------

/** Interface text in a token style and colour. */
@Composable
fun AkText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = AkTheme.colors.t1,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        style = style.copy(color = color),
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The large title of a top-level screen (L01: 20 dp in, 8 dp under the status bar, 52 dp row). */
@Composable
fun LargeTitle(text: String, modifier: Modifier = Modifier) {
    // At least the board's 52 dp, taller when the font scale grows (X08),
    // so Bangla and Hindi matras are never cut.
    Box(modifier.heightIn(min = 52.dp).padding(start = 20.dp, end = 16.dp), contentAlignment = Alignment.CenterStart) {
        AkText(text, AkTheme.type.largeTitle, Modifier.semantics { heading() }, maxLines = 1)
    }
}

// --- glass buttons -------------------------------------------------------------

/**
 * A round glass icon button (F03 `.ib`, 48 dp; the tab bar's search
 * button is the 62 dp one). [label] is what TalkBack reads.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = AkTheme.colors.t1,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(interaction)
            .glass(CircleShape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AkIcon(icon, tint)
    }
}

// --- bevel button ----------------------------------------------------------------

/**
 * The bevel round button (F03 `.bv`): a lit embossed rim and soft inner
 * light, for buttons that float over content (the reader's page arrows,
 * 56 dp). Pressed it sinks to 0.94; [held] marks hold-to-repeat with the
 * orange rim and ring.
 */
@Composable
fun BevelButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    held: Boolean = false,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val c = AkTheme.colors
    val pressed by interaction.collectIsPressedAsState()
    val deep = pressed || held
    val rimTop = if (held) c.accentInk else c.bevelRimTop
    val rimBottom = if (held) c.accentInk.copy(alpha = 0.7f) else c.bevelRimBottom
    Box(
        modifier
            .size(size)
            .pressScale(interaction, pressedScale = 0.94f)
            .then(if (held) Modifier.holdRing(c.accentTint) else Modifier)
            .dropShadow(CircleShape, Shadow(radius = if (deep) 8.dp else 18.dp, color = Color.Black.copy(alpha = if (deep) 0.25f else 0.3f), offset = DpOffset(0.dp, if (deep) 3.dp else 8.dp)))
            .dropShadow(CircleShape, Shadow(radius = 1.dp, color = Color.Black.copy(alpha = 0.18f), offset = DpOffset(0.dp, 1.dp)))
            .bevelBackdrop(CircleShape)
            .background(Brush.verticalGradient(listOf(c.bevelTop, c.bevelBottom)))
            .innerShadow(CircleShape, Shadow(radius = if (deep) 10.dp else 5.dp, color = c.bevelInner, offset = DpOffset(0.dp, if (deep) 4.dp else 2.dp)))
            .innerShadow(CircleShape, Shadow(radius = 8.dp, color = Color.White.copy(alpha = 0.16f), spread = (-2).dp, offset = DpOffset(0.dp, (-3).dp)))
            .border(
                1.5.dp,
                Brush.verticalGradient(
                    0f to rimTop,
                    0.38f to Color.White.copy(alpha = 0.2f),
                    0.62f to Color.White.copy(alpha = 0.12f),
                    1f to rimBottom,
                ),
                CircleShape,
            )
            .drawBehind { innerRing() }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AkIcon(icon, if (held) c.accentInk else c.t1)
    }
}

/** F03 `.bv::after`: a 3 dp inset ring, dark at the top, light at the bottom. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.innerRing() {
    val inset = 3.dp.toPx()
    val r = size.minDimension / 2f - inset
    drawCircle(
        brush = Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.22f),
            0.2f to Color.Transparent,
            0.8f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.22f),
            startY = inset,
            endY = size.height - inset,
        ),
        radius = r,
        center = Offset(size.width / 2f, size.height / 2f),
        style = Stroke(width = 1.dp.toPx()),
    )
}

/** F03 `.bv.is-hold`: a 4 dp ring in the accent tint around the button. */
private fun Modifier.holdRing(color: Color): Modifier = drawBehind {
    val w = 4.dp.toPx()
    drawCircle(color, radius = size.minDimension / 2f + w / 2f, style = Stroke(width = w))
}

// --- tab bar ---------------------------------------------------------------------

/** One tab: its label (also its TalkBack name) and icon. */
@Immutable
data class TabItem(val label: String, val icon: ImageVector)

/**
 * The tab bar (F03 section 5, the Library bar, the only one): a glass
 * capsule 62 dp high with 4 dp padding; the selected tab sits in the lens
 * and only the lens moves (Lens spring). It never collapses. Place it 16 dp
 * from the left and 8 dp above the gesture area, with the search button
 * on its right ([TabBarRow]).
 */
@Composable
fun TabBar(
    tabs: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AkTheme.colors
    val reduceMotion = LocalReduceMotion.current
    BoxWithConstraints(
        modifier
            .height(62.dp)
            .glass(RoundedCornerShape(31.dp), GlassKind.TabBar)
            .padding(4.dp),
    ) {
        val tabWidth = maxWidth / tabs.size
        val lensX by animateDpAsState(
            targetValue = tabWidth * selected,
            animationSpec = if (reduceMotion) snap() else AkSprings.Lens.spec(),
            label = "lens",
        )
        Box(
            Modifier
                .offset(x = lensX)
                .width(tabWidth)
                .fillMaxHeight()
                .background(c.lens, RoundedCornerShape(27.dp)),
        )
        Row(Modifier.fillMaxHeight().selectableGroup()) {
            tabs.forEachIndexed { i, tab ->
                Tab(tab, i == selected, { onSelect(i) }, Modifier.width(tabWidth))
            }
        }
    }
}

@Composable
private fun Tab(tab: TabItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val color = if (selected) c.accentInk else c.t1
    Column(
        modifier
            .fillMaxHeight()
            .background(if (pressed && !selected) c.fill3 else Color.Transparent, RoundedCornerShape(27.dp))
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AkIcon(tab.icon, color)
        Spacer(Modifier.height(2.dp))
        AkText(tab.label, cappedTabLabel(), color = color, maxLines = 1)
    }
}

/** Tab labels follow the font scale up to 14 sp (X08). */
@Composable
private fun cappedTabLabel(): TextStyle {
    val style = AkTheme.type.tabLabel
    val scale = LocalDensity.current.fontScale
    val cap = 14f
    return if (style.fontSize.value * scale <= cap) {
        style
    } else {
        style.copy(fontSize = (cap / scale).sp, lineHeight = (cap * 1.2f / scale).sp)
    }
}

/**
 * The bottom row of every top-level screen: the tab bar and the round
 * search button (62 dp, F03 `.srch`), 16 dp from the sides and 8 dp above
 * the gesture area (apply the navigation bar inset outside).
 */
@Composable
fun TabBarRow(
    tabs: List<TabItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    searchLabel: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabBar(tabs, selected, onSelect, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        GlassIconButton(AkIcons.Search, searchLabel, onSearch, size = 62.dp)
    }
}
