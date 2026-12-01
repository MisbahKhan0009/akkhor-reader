package dev.akkhor.reader.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The F03 text button (`.btn`): 50 dp tall, a 25 dp capsule. [primary]
 * is filled with the accent; otherwise it sits on the quiet fill with
 * accent ink. Disabled at 38% opacity.
 */
@Composable
fun AkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(25.dp)
    Box(
        modifier
            .heightIn(min = 50.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .pressScale(interaction)
            .clip(shape)
            .background(if (primary) c.accent else c.fill1, shape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        AkText(
            text,
            AkTheme.type.headline.copy(fontWeight = FontWeight.SemiBold),
            color = if (primary) c.onAccent else c.accentInk,
            maxLines = 2,
        )
    }
}

/**
 * The F03 chip (`.chip`): 40 dp tall, a 20 dp capsule on the quiet fill;
 * chosen, it takes the accent tint and ink. TalkBack hears it as a tab
 * in a row of choices.
 */
@Composable
fun AkChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glass: Boolean = false,
) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(20.dp)
    val ground = when {
        selected -> Modifier.background(c.accentTint, shape)
        glass -> Modifier.glass(shape, floating = false)
        else -> Modifier.background(c.fill1, shape)
    }
    Box(
        modifier
            .heightIn(min = 40.dp)
            .pressScale(interaction)
            .clip(shape)
            .then(ground)
            .selectable(selected, interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        AkText(
            text,
            AkTheme.type.subhead.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
            color = if (selected) c.accentInk else c.t1,
            maxLines = 1,
        )
    }
}
