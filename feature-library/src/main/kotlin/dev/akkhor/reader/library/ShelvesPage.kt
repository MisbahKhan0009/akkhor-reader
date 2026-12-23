package dev.akkhor.reader.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.glass
import kotlinx.coroutines.launch

/** What L10 can do to the shelves; every change is saved at once. */
internal class ShelfActions(
    val rename: (Long, String) -> Unit,
    val delete: (ShelfCount) -> Unit,
    val create: (String) -> Unit,
    val reorder: (List<Long>) -> Unit,
    val enable: (ShelfCount, Boolean) -> Unit,
)

/** How far a row is drawn from its place while it settles there. */
private class Settling {
    var px by mutableFloatStateOf(0f)
    var jumps by mutableIntStateOf(0)
        private set

    fun jump(by: Float) {
        px += by
        jumps++
    }
}

/**
 * Shelves (L10), a page over the Library. Tap a name to rename it, drag
 * the handle to reorder with a tick for each place passed, swipe left to
 * delete the shelf (its books stay, with Undo). TalkBack gets the same as
 * actions: move up, move down, delete. The automatic shelves are switches
 * under the custom ones.
 */
@Composable
internal fun ShelvesPage(
    shelves: List<ShelfCount>,
    fans: Map<Long, List<BookEntity>>,
    language: String,
    actions: ShelfActions,
    onClose: () -> Unit,
) {
    val c = AkTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val grow = rememberGrow()
    val close = { grow.close(onClose) }
    BackHandler(onBack = close)
    val title = stringResource(R.string.shelves_title)
    AnimatedVisibility(
        visibleState = grow.visible,
        enter = if (reduceMotion) fadeIn(AkSprings.fade(150)) else slideInHorizontally(AkSprings.Sheet.spec()) { it } + fadeIn(AkSprings.fade()),
        exit = if (reduceMotion) fadeOut(AkSprings.fade(150)) else slideOutHorizontally(AkSprings.Press.spec()) { it } + fadeOut(AkSprings.fade()),
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(c.bg)
                .semantics { paneTitle = title }
                .imePadding()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        ) {
            RoundButton(AkIcons.ChevronLeft, stringResource(R.string.shelves_back), close)
            AkText(title, AkTheme.type.largeTitle, Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() }, maxLines = 1)
            AkText(stringResource(R.string.shelves_hint), AkTheme.type.subhead, Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp), color = c.t2)
            GroupTitle(stringResource(R.string.shelves_mine))
            MyShelves(shelves.custom(), fans, language, actions)
            // Room makes the automatic shelves; an empty list is only the first moment.
            val auto = shelves.filter { it.auto != null }
            if (auto.isNotEmpty()) {
                GroupTitle(stringResource(R.string.shelves_auto))
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), floating = false)) {
                    auto.forEachIndexed { i, s ->
                        if (i > 0) Hairline()
                        AutoRow(s, language) { actions.enable(s, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    AkText(
        text,
        AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
        Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        color = AkTheme.colors.t2,
    )
}

@Composable
private fun AutoRow(shelf: ShelfCount, language: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(shelf.enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkText(shelfName(shelf), AkTheme.type.body, Modifier.weight(1f), maxLines = 1)
        AkText(LibraryLogic.digits(shelf.count.toString(), language), AkTheme.type.subhead, color = AkTheme.colors.t2)
        SwitchFace(shelf.enabled)
    }
}

@Composable
private fun MyShelves(custom: List<ShelfCount>, fans: Map<Long, List<BookEntity>>, language: String, actions: ShelfActions) {
    val c = AkTheme.colors
    val view = LocalView.current
    val reduceMotion = LocalReduceMotion.current
    val byId = custom.associateBy { it.id }
    val saved = custom.map { it.id }
    var drag by remember { mutableStateOf<DragOrder?>(null) }
    // The order on screen: Room's, and after a drop the dropped one until Room has it.
    var order by remember { mutableStateOf(saved) }
    LaunchedEffect(saved) { if (drag == null) order = saved }
    val onScreen = (drag?.ids ?: order).filter { it in byId }.let { it + saved.filter { id -> id !in it } }
    // The drag handler lives as long as its row, so it reads these through state.
    val current by rememberUpdatedState(onScreen)
    val savedNow by rememberUpdatedState(saved)
    val now by rememberUpdatedState(actions)
    val heights = remember { HashMap<Long, Float>() }
    val settling = remember { HashMap<Long, Settling>() }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var typing by rememberSaveable { mutableStateOf("") }

    fun move(id: Long, by: Int): Boolean {
        val next = movedBy(current, id, by) ?: return false
        order = next
        now.reorder(next)
        return true
    }

    fun dragBy(dy: Float) {
        val before = drag ?: return
        val after = before.moved(dy) { heights[it] ?: 0f }
        if (after.ids != before.ids) {
            view.haptic(DragHaptic.TICK)
            // The rows that made room are drawn where they were, then slide.
            val h = heights[before.dragged] ?: 0f
            after.ids.forEachIndexed { i, id ->
                val was = before.ids.indexOf(id)
                if (id != before.dragged && was != i) settling[id]?.jump(if (was > i) h else -h)
            }
        }
        drag = after
    }

    fun drop() {
        val d = drag ?: return
        drag = null
        order = d.ids
        settling[d.dragged]?.jump(d.offset)
        view.haptic(DragHaptic.END)
        if (d.ids != savedNow) now.reorder(d.ids)
    }

    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), floating = false)) {
        onScreen.forEach { id ->
            key(id) {
                val s = byId.getValue(id)
                val settle = remember { settling.getOrPut(id) { Settling() } }
                LaunchedEffect(settle.jumps) {
                    if (settle.px == 0f) return@LaunchedEffect
                    if (reduceMotion) {
                        settle.px = 0f
                    } else {
                        animate(settle.px, 0f, animationSpec = AkSprings.Snappy.spec()) { v, _ -> settle.px = v }
                    }
                }
                val held = drag?.dragged == id
                Column(
                    Modifier
                        .onSizeChanged { heights[id] = it.height.toFloat() }
                        .zIndex(if (held) 1f else 0f)
                        .graphicsLayer {
                            translationY = settle.px + (drag?.takeIf { it.dragged == id }?.offset ?: 0f)
                            val scale = if (drag?.dragged == id) 1.02f else 1f
                            scaleX = scale
                            scaleY = scale
                        },
                ) {
                    ShelfRow(
                        shelf = s,
                        fan = fans[id].orEmpty(),
                        language = language,
                        held = held,
                        editing = editing == id,
                        onEdit = { editing = if (it) id else null },
                        onRename = { name -> actions.rename(id, name) },
                        onDelete = {
                            editing = null
                            actions.delete(s)
                        },
                        onMove = { by -> move(id, by) },
                        handle = Modifier.pointerInput(id) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    editing = null
                                    drag = DragOrder(current, id, 0f)
                                    view.haptic(DragHaptic.START)
                                },
                                onDragEnd = { drop() },
                                onDragCancel = { drop() },
                            ) { change, dy ->
                                change.consume()
                                dragBy(dy)
                            }
                        },
                    )
                    Hairline()
                }
            }
        }
        val create = {
            val name = typing.trim()
            if (name.isNotEmpty()) actions.create(name)
            typing = ""
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShelfNameField(typing, { typing = it }, create, Modifier.weight(1f))
            RoundButton(AkIcons.Plus, stringResource(R.string.shelf_add), create, ground = c.accentTint)
        }
    }
}

@Composable
private fun ShelfRow(
    shelf: ShelfCount,
    fan: List<BookEntity>,
    language: String,
    held: Boolean,
    editing: Boolean,
    onEdit: (Boolean) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Boolean,
    handle: Modifier,
) {
    val c = AkTheme.colors
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val swipe = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(0) }
    val delete by rememberUpdatedState(onDelete)
    val up = stringResource(R.string.shelf_move_up)
    val down = stringResource(R.string.shelf_move_down)
    val remove = stringResource(R.string.shelf_delete, shelf.name)
    val talkBack = Modifier.semantics {
        customActions = listOf(
            CustomAccessibilityAction(up) { onMove(-1) },
            CustomAccessibilityAction(down) { onMove(1) },
            CustomAccessibilityAction(remove) {
                onDelete()
                true
            },
        )
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
        if (swipe.value < 0f) {
            Box(Modifier.matchParentSize().background(c.red.copy(alpha = 0.22f)).padding(end = 20.dp), contentAlignment = Alignment.CenterEnd) {
                AkText(stringResource(R.string.delete), AkTheme.type.headline, color = c.red)
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipe.value }
                // Its own ground only while it moves over something.
                .then(if (held || swipe.value < 0f) Modifier.background(c.glassSolid) else Modifier)
                .pointerInput(editing) {
                    if (editing) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                val gone = swipe.value < -width / 3f
                                val to = if (gone) -width.toFloat() else 0f
                                if (reduceMotion) swipe.snapTo(to) else swipe.animateTo(to, AkSprings.Sheet.spec())
                                if (gone) delete()
                            }
                        },
                        onDragCancel = { scope.launch { swipe.snapTo(0f) } },
                    ) { change, dx ->
                        change.consume()
                        scope.launch { swipe.snapTo((swipe.value + dx).coerceIn(-width.toFloat(), 0f)) }
                    }
                }
                .heightIn(min = 72.dp)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ShelfFan(fan)
            if (editing) {
                RenameField(shelf.name, Modifier.weight(1f), onRename) { onEdit(false) }
                RoundButton(LibraryIcons.Delete, remove, onDelete)
            } else {
                val rename = stringResource(R.string.shelf_rename, shelf.name)
                val interaction = remember { MutableInteractionSource() }
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(interaction, indication = null, onClickLabel = rename, role = Role.Button) { onEdit(true) }
                        .then(talkBack),
                    verticalArrangement = Arrangement.Center,
                ) {
                    AkText(shelf.name, AkTheme.type.headline, maxLines = 1)
                    AkText(booksText(shelf.count, language), AkTheme.type.footnote, color = c.t2, maxLines = 1)
                }
                val label = stringResource(R.string.shelf_reorder, shelf.name)
                Box(
                    Modifier
                        .size(48.dp)
                        .then(handle)
                        .semantics { contentDescription = label }
                        .then(talkBack),
                    contentAlignment = Alignment.Center,
                ) {
                    AkIcon(LibraryIcons.Handle, c.t2)
                }
            }
        }
    }
}

/** The inline rename: saved with the keyboard's Done, or by tapping anywhere else. An empty name keeps the old one. */
@Composable
private fun RenameField(name: String, modifier: Modifier, onRename: (String) -> Unit, onEnd: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(name) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val save = {
        val typed = text.trim()
        if (typed.isNotEmpty() && typed != name) onRename(typed)
        onEnd()
    }
    ShelfNameField(
        value = text,
        onValue = { text = it },
        onDone = save,
        modifier = modifier
            .focusRequester(focus)
            .onFocusChanged {
                if (it.hasFocus) focused = true else if (focused) save()
            },
        hint = stringResource(R.string.shelf_name_hint),
    )
}
