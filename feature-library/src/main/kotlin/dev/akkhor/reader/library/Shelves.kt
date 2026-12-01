package dev.akkhor.reader.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassIconButton
import dev.akkhor.reader.design.Hairline

/** The custom shelves (automatic ones are switches in L10, later). */
internal fun List<ShelfCount>.custom() = filter { it.auto == null }

/**
 * Add to shelf (L11) for one book: a check per shelf, a new shelf typed
 * inline and ticked, and Done applies all of it in one transaction.
 * [onDone] gets the shelves to add, to remove, and new names to create.
 */
@Composable
internal fun AddToShelfPanel(
    shelves: List<ShelfCount>,
    member: Set<Long>,
    onDismiss: () -> Unit,
    onDone: (add: List<Long>, remove: List<Long>, create: List<String>) -> Unit,
) {
    val c = AkTheme.colors
    var checked by remember { mutableStateOf(member) }
    var created by remember { mutableStateOf(listOf<String>()) }
    var typing by remember { mutableStateOf("") }
    val title = stringResource(R.string.menu_add_to_shelf)
    Popup(alignment = Alignment.Center, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier
                .width(300.dp)
                .heightIn(max = 520.dp)
                .clip(shape)
                .background(c.glassSolid, shape)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
                .semantics { paneTitle = title },
        ) {
            AkText(title, AkTheme.type.headline, Modifier.padding(16.dp).semantics { heading() })
            shelves.custom().forEach { s ->
                CheckRow(s.name, s.id in checked) { on -> checked = if (on) checked + s.id else checked - s.id }
                Hairline()
            }
            created.forEach { name ->
                CheckRow(name, true) { on -> if (!on) created = created - name }
                Hairline()
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    val hint = stringResource(R.string.shelf_new)
                    if (typing.isEmpty()) AkText(hint, AkTheme.type.body, color = c.t3)
                    BasicTextField(
                        value = typing,
                        onValueChange = { typing = it.take(60) },
                        singleLine = true,
                        textStyle = AkTheme.type.body.copy(color = c.t1),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            val name = typing.trim()
                            if (name.isNotEmpty() && name !in created) created = created + name
                            typing = ""
                        }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                    )
                }
                GlassIconButton(AkIcons.Plus, stringResource(R.string.shelf_add), {
                    val name = typing.trim()
                    if (name.isNotEmpty() && name !in created) created = created + name
                    typing = ""
                })
            }
            AkButton(stringResource(R.string.done), {
                val name = typing.trim()
                val all = if (name.isNotEmpty() && name !in created) created + name else created
                onDone((checked - member).toList(), (member - checked).toList(), all)
            }, Modifier.fillMaxWidth().padding(16.dp))
        }
    }
}

@Composable
private fun CheckRow(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val c = AkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(on, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(if (on) c.accent else c.fill2),
            contentAlignment = Alignment.Center,
        ) {
            if (on) AkIcon(AkIcons.Check, c.onAccent, size = 16.dp)
        }
        AkText(text, AkTheme.type.body, Modifier.weight(1f), maxLines = 1)
    }
}

/**
 * Shelves (L10, in part): rename inline, delete (books stay) with Undo,
 * and a new shelf. Drag to reorder and the automatic shelves come later.
 */
@Composable
internal fun ShelvesPanel(
    shelves: List<ShelfCount>,
    onRename: (Long, String) -> Unit,
    onDelete: (ShelfCount) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = AkTheme.colors
    var typing by remember { mutableStateOf("") }
    val title = stringResource(R.string.shelves_title)
    Popup(alignment = Alignment.Center, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier
                .width(320.dp)
                .heightIn(max = 560.dp)
                .clip(shape)
                .background(c.glassSolid, shape)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
                .semantics { paneTitle = title },
        ) {
            AkText(title, AkTheme.type.headline, Modifier.padding(16.dp).semantics { heading() })
            shelves.custom().forEach { s ->
                key(s.id) {
                var name by remember(s.id) { mutableStateOf(s.name) }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it.take(60) },
                        singleLine = true,
                        textStyle = AkTheme.type.body.copy(color = c.t1),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onRename(s.id, name.trim()) }),
                        modifier = Modifier.weight(1f),
                    )
                    GlassIconButton(AkIcons.Plus, stringResource(R.string.shelf_delete, s.name), { onDelete(s) }, Modifier.padding(start = 8.dp).rotate(45f))
                }
                Hairline()
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    val hint = stringResource(R.string.shelf_new)
                    if (typing.isEmpty()) AkText(hint, AkTheme.type.body, color = c.t3)
                    BasicTextField(
                        value = typing,
                        onValueChange = { typing = it.take(60) },
                        singleLine = true,
                        textStyle = AkTheme.type.body.copy(color = c.t1),
                        cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (typing.isNotBlank()) onCreate(typing.trim())
                            typing = ""
                        }),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                    )
                }
                GlassIconButton(AkIcons.Plus, stringResource(R.string.shelf_add), {
                    if (typing.isNotBlank()) onCreate(typing.trim())
                    typing = ""
                })
            }
            AkButton(stringResource(R.string.done), onDismiss, Modifier.fillMaxWidth().padding(16.dp), primary = false)
        }
    }
}
