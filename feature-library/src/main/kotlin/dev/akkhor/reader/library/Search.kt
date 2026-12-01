package dev.akkhor.reader.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassIconButton
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.design.pressScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Keeps [text] as the newest of the last ten searches, on this phone only. */
internal fun rememberSearch(context: android.content.Context, text: String) {
    if (text.isBlank()) return
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        AkkhorDatabase.get(context).recentSearches().add(text, System.currentTimeMillis())
    }
}

/**
 * The search field of L08: the round search button grown into a 52 dp
 * glass capsule docked above the keyboard. Every keystroke filters the
 * Library's titles and authors; the keyboard's search key keeps the
 * text as a recent search. [onClose] puts the tab bar back.
 */
@Composable
fun LibrarySearchField(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val c = AkTheme.colors
    val hint = stringResource(R.string.search_hint)
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 52.dp)
                .glass(RoundedCornerShape(26.dp))
                .padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AkIcon(AkIcons.Search, c.t2)
            Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (query.isEmpty()) AkText(hint, AkTheme.type.body, color = c.t3, maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = AkTheme.type.body.copy(color = c.t1),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { rememberSearch(context, query) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics { contentDescription = hint },
                )
            }
        }
        GlassIconButton(AkIcons.ChevronLeft, stringResource(R.string.search_close), onClose, size = 52.dp)
    }
}

/** A recent search row: tap to search it again. */
@Composable
internal fun RecentRow(text: String, onPick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .pressScale(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onPick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkIcon(AkIcons.Search, AkTheme.colors.t3)
        AkText(text, AkTheme.type.body, maxLines = 1)
    }
}
