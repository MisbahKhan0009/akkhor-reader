package dev.akkhor.reader.reader

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.design.AaMark
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassIconButton
import dev.akkhor.reader.design.GlassKind
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.ReaderIcons
import dev.akkhor.reader.design.ReadingTheme
import dev.akkhor.reader.design.ReadingThemes
import dev.akkhor.reader.design.Segment
import dev.akkhor.reader.design.SegmentedChoice
import dev.akkhor.reader.design.StepSlider
import dev.akkhor.reader.design.SwitchKnob
import dev.akkhor.reader.design.glass
import dev.akkhor.reader.reader.logic.BookFont
import dev.akkhor.reader.reader.logic.Chapter
import dev.akkhor.reader.reader.logic.Margins
import dev.akkhor.reader.reader.logic.PageLabel
import dev.akkhor.reader.reader.logic.PageTurnStyle
import dev.akkhor.reader.reader.logic.ReaderAppearance
import dev.akkhor.reader.reader.logic.Spacing
import dev.akkhor.reader.reader.logic.typedNumber
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Something that grows out of the control at ([originX], [originY]) of its own size, and shrinks back into it; a fade with Remove animations. */
@Composable
internal fun Grow(visible: Boolean, originX: Float, originY: Float, modifier: Modifier = Modifier, menu: Boolean = false, content: @Composable () -> Unit) {
    val still = LocalReduceMotion.current
    val origin = TransformOrigin(originX, originY)
    val spring = if (menu) AkSprings.Lens else AkSprings.Sheet
    AnimatedVisibility(
        visible,
        modifier,
        enter = if (still) fadeIn(AkSprings.fade(150)) else scaleIn(spring.spec(), 0.3f, origin) + fadeIn(AkSprings.fade(200)),
        exit = if (still) fadeOut(AkSprings.fade(150)) else scaleOut(AkSprings.Sheet.spec(), 0.3f, origin) + fadeOut(AkSprings.fade(200)),
    ) { content() }
}

/** A glass sheet 8 dp in from the edges, [height] of the screen high (F03). Close, Back or a drag down on its top closes it. */
@Composable
private fun Sheet(title: String, height: Float, onClose: () -> Unit, content: @Composable () -> Unit) {
    var dragged by remember { mutableStateOf(0f) }
    Column(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight(height)
            .padding(8.dp)
            .graphicsLayer { translationY = dragged }
            .glass(RoundedCornerShape(36.dp), GlassKind.TextCarrying)
            // Taps on the sheet's own ground stop here.
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { paneTitle = title }
            .padding(horizontal = 16.dp),
    ) {
        Column(
            Modifier.pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (dragged > 96.dp.toPx()) onClose() else dragged = 0f },
                    onDragCancel = { dragged = 0f },
                ) { _, dy -> dragged = (dragged + dy).coerceAtLeast(0f) }
            },
        ) {
            Box(Modifier.padding(top = 8.dp, bottom = 6.dp).align(Alignment.CenterHorizontally).size(36.dp, 5.dp).background(AkTheme.colors.fill2, RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                GlassIconButton(ReaderIcons.Close, stringResource(R.string.close), onClose)
                AkText(title, AkTheme.type.headline, Modifier.align(Alignment.Center).semantics { heading() })
            }
        }
        content()
    }
}

// --- S03 contents ---------------------------------------------------------------

/** The table of contents (S03), opened with the current chapter in the upper third. Only it is orange. */
@Composable
internal fun ContentsSheet(session: ReaderSession, words: ReaderWords, onPick: (Chapter) -> Unit, onClose: () -> Unit) {
    val c = AkTheme.colors
    val current = session.shot?.window?.current
    val progress = session.progress
    val all = session.chapters.all
    val now = session.chapters.indexAt(progress)
    Sheet(stringResource(R.string.contents), 0.86f, onClose) {
        if (current != null) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                AkText(words.place(session, current.ref, progress), AkTheme.type.footnote, color = c.t2)
                if (all.isNotEmpty() && session.count != null) AkText(stringResource(R.string.unit_page), AkTheme.type.footnote, color = c.t2)
            }
        }
        if (all.isEmpty()) {
            AkText(stringResource(R.string.no_contents), AkTheme.type.body, Modifier.padding(8.dp), color = c.t2)
            return@Sheet
        }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (now - 2).coerceAtLeast(0))
        val lowest = remember(all) { all.minOf { it.level } }
        LazyColumn(
            // As tall as its rows, up to the sheet.
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.fill3),
            state = list,
        ) {
            itemsIndexed(all) { i, chapter ->
                val page = session.count?.let { n -> n.chapters.getOrNull(i)?.let { n.numbers.pageOf(it) } }
                val end = all.getOrNull(i + 1)?.progress ?: 1.0
                val part = when {
                    i > now -> 0f
                    i < now -> 1f
                    end <= chapter.progress -> 0f
                    else -> ((progress - chapter.progress) / (end - chapter.progress)).toFloat().coerceIn(0f, 1f)
                }
                ChapterRow(chapter, chapter.level - lowest, i == now, part, page?.let(words::number), words, first = i == 0) { onPick(chapter) }
            }
        }
    }
}

@Composable
private fun ChapterRow(chapter: Chapter, depth: Int, now: Boolean, part: Float, page: String?, words: ReaderWords, first: Boolean, onClick: () -> Unit) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Column {
        if (!first) Hairline(Modifier.padding(start = 32.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .background(if (now) c.accentTint else Color.Transparent)
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .semantics { selected = now }
                .padding(start = 14.dp + 14.dp * depth.coerceAtMost(4), end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(22.dp).drawBehind {
                    val line = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round)
                    val inset = 2.dp.toPx()
                    val side = Size(size.width - 2 * inset, size.height - 2 * inset)
                    drawArc(c.t3.copy(alpha = 0.7f), 0f, 360f, false, Offset(inset, inset), side, style = line)
                    if (part > 0f) drawArc(if (now) c.accent else c.t2, -90f, 360f * part, false, Offset(inset, inset), side, style = line)
                },
            )
            Column(Modifier.weight(1f)) {
                AkText(chapter.title, if (now) AkTheme.type.headline else AkTheme.type.body, maxLines = 2)
                if (now) {
                    AkText(
                        words.of(R.string.reading_now, words.number((part * 100).roundToInt())),
                        AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = c.accentInk,
                    )
                }
            }
            if (page != null) AkText(page, AkTheme.type.subhead, color = c.t2)
        }
    }
}

// --- S05 appearance -----------------------------------------------------------------

/** Appearance (S05): no scrim, a bit over half the screen, so the page shows every change as it is made. */
@Composable
internal fun AppearanceSheet(session: ReaderSession, words: ReaderWords, onClose: () -> Unit) {
    val look = session.look
    val view = session.pageView
    Sheet(stringResource(R.string.appearance), 0.56f, onClose) {
        ThemeRow(session.theme, view, session.original) { t ->
            session.changeLook(if (view) look.copy(pageTheme = t?.id) else look.copy(theme = t?.id))
        }
        Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
                .background(AkTheme.colors.fill3, RoundedCornerShape(20.dp)),
        ) {
            if (!view) TextRows(look, words) { session.changeLook(it) }
            LookRow(stringResource(R.string.page_label), first = view) {
                SegmentedChoice(
                    listOf(
                        Segment(stringResource(R.string.label_page)),
                        Segment(stringResource(R.string.label_percent)),
                        Segment(stringResource(R.string.label_off)),
                    ),
                    look.label.ordinal,
                    { session.changeLook(look.copy(label = PageLabel.entries[it])) },
                    Modifier.width(196.dp),
                )
            }
        }
    }
}

@Composable
private fun TextRows(look: ReaderAppearance, words: ReaderWords, onLook: (ReaderAppearance) -> Unit) {
    val c = AkTheme.colors
    LookRow(stringResource(R.string.font), first = true) {
        SegmentedChoice(
            listOf(Segment(stringResource(R.string.font_serif)), Segment(stringResource(R.string.font_sans))),
            look.font.ordinal,
            { onLook(look.copy(font = BookFont.entries[it])) },
            Modifier.width(180.dp),
        )
    }
    LookRow(stringResource(R.string.text_size)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StepSlider(
                look.size,
                ReaderAppearance.MIN_SIZE,
                ReaderAppearance.MAX_SIZE,
                stringResource(R.string.text_size),
                words.number(look.size),
                { onLook(look.copy(size = it)) },
                Modifier.width(170.dp),
            )
            AkText(words.number(look.size), AkTheme.type.subhead, Modifier.width(24.dp), color = c.t2, maxLines = 1)
        }
    }
    LookRow(stringResource(R.string.line_spacing)) {
        SegmentedChoice(
            listOf(
                Segment(stringResource(R.string.spacing_tight), ReaderIcons.LinesTight),
                Segment(stringResource(R.string.spacing_normal), ReaderIcons.LinesNormal),
                Segment(stringResource(R.string.spacing_loose), ReaderIcons.LinesLoose),
            ),
            look.spacing.ordinal,
            { onLook(look.copy(spacing = Spacing.entries[it])) },
            Modifier.width(150.dp),
        )
    }
    LookRow(stringResource(R.string.margins)) {
        SegmentedChoice(
            listOf(
                Segment(stringResource(R.string.margins_narrow), ReaderIcons.MarginsNarrow),
                Segment(stringResource(R.string.spacing_normal), ReaderIcons.MarginsNormal),
                Segment(stringResource(R.string.margins_wide), ReaderIcons.MarginsWide),
            ),
            look.margins.ordinal,
            { onLook(look.copy(margins = Margins.entries[it])) },
            Modifier.width(150.dp),
        )
    }
    LookRow(stringResource(R.string.page_turn)) {
        SegmentedChoice(
            listOf(Segment(stringResource(R.string.turn_paged)), Segment(stringResource(R.string.turn_scroll))),
            look.turn.ordinal,
            { onLook(look.copy(turn = PageTurnStyle.entries[it])) },
            Modifier.width(150.dp),
        )
    }
    LookRow(
        stringResource(R.string.justify_text),
        modifier = Modifier.toggleable(look.justify, remember { MutableInteractionSource() }, indication = null, role = Role.Switch) {
            onLook(look.copy(justify = it))
        },
    ) { SwitchKnob(look.justify) }
}

@Composable
private fun LookRow(name: String, modifier: Modifier = Modifier, first: Boolean = false, control: @Composable () -> Unit) {
    Column {
        if (!first) Hairline()
        Row(
            modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AkText(name, AkTheme.type.body, Modifier.weight(1f), maxLines = 2)
            control()
        }
    }
}

/** The themes; pages of a PDF or comic also have Original, as printed. */
@Composable
private fun ThemeRow(chosen: ReadingTheme, pages: Boolean, original: Boolean, onPick: (ReadingTheme?) -> Unit) {
    val names = listOf(R.string.theme_paper, R.string.theme_sepia, R.string.theme_dusk, R.string.theme_night)
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 12.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (pages) Swatch(stringResource(R.string.theme_original), Color.White, Color.Black, original, Modifier.weight(1f)) { onPick(null) }
        ReadingThemes.all.forEachIndexed { i, t ->
            Swatch(stringResource(names[i]), t.page, t.ink, !original && t.id == chosen.id, Modifier.weight(1f)) { onPick(t) }
        }
    }
}

@Composable
private fun Swatch(name: String, page: Color, ink: Color, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = AkTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.selectable(chosen, interaction, indication = null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .then(if (chosen) Modifier.border(2.dp, c.accent, shape) else Modifier)
                .padding(if (chosen) 4.dp else 0.dp)
                .background(page, if (chosen) RoundedCornerShape(12.dp) else shape)
                .border(0.5.dp, c.t2.copy(alpha = 0.4f), if (chosen) RoundedCornerShape(12.dp) else shape),
            contentAlignment = Alignment.Center,
        ) { AaMark(ink, 22.dp) }
        AkText(
            name,
            AkTheme.type.footnote.copy(fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium),
            color = if (chosen) c.accentInk else c.t2,
            maxLines = 1,
        )
    }
}

// --- S10 more --------------------------------------------------------------------------

/** The More menu (S10). */
@Composable
internal fun MoreMenu(session: ReaderSession, onGoTo: () -> Unit, onDetails: () -> Unit, onFolder: () -> Unit, onDone: () -> Unit) {
    val c = AkTheme.colors
    val look = session.look
    Column(
        Modifier
            .width(250.dp)
            .glass(RoundedCornerShape(26.dp), GlassKind.TextCarrying)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceAround) {
            MenuIcon(ReaderIcons.Info, stringResource(R.string.book_details), onDetails)
            MenuIcon(ReaderIcons.PageNumber, stringResource(R.string.go_to_page), onGoTo)
            val lock = stringResource(R.string.lock_rotation)
            Box(
                Modifier
                    .size(48.dp)
                    .background(if (look.lockRotation) c.accentTint else Color.Transparent, RoundedCornerShape(24.dp))
                    .toggleable(look.lockRotation, remember { MutableInteractionSource() }, indication = null, role = Role.Switch) {
                        session.changeLook(look.copy(lockRotation = it))
                        onDone()
                    }
                    .semantics { contentDescription = lock },
                contentAlignment = Alignment.Center,
            ) { AkIcon(ReaderIcons.RotationLock, if (look.lockRotation) c.accentInk else c.t1) }
        }
        Hairline(Modifier.padding(end = 16.dp))
        if (session.canReflow) {
            MenuRow(stringResource(if (look.reflow) R.string.show_pages else R.string.reflow_text), ReaderIcons.Reflow) {
                session.changeLook(look.copy(reflow = !look.reflow))
                onDone()
            }
        }
        MenuRow(stringResource(R.string.show_in_folder), ReaderIcons.Folder, onFolder)
    }
}

@Composable
private fun MenuIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { AkIcon(icon, AkTheme.colors.t1) }
}

@Composable
private fun MenuRow(text: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AkText(text, AkTheme.type.body, Modifier.weight(1f))
        AkIcon(icon, AkTheme.colors.t1)
    }
}

// --- S11 go to page -----------------------------------------------------------------------

/**
 * Go to page (S11): a page number or a percentage, in ASCII, Bangla or
 * Hindi digits. A number out of range shakes the field and stays.
 */
@Composable
internal fun GoToPanel(session: ReaderSession, words: ReaderWords, onDone: () -> Unit) {
    val c = AkTheme.colors
    val numbers = session.count?.numbers
    var percent by rememberSaveable { mutableIntStateOf(if (numbers == null) 1 else 0) }
    val byPercent = percent == 1
    val current = session.shot?.window?.current
    val here = if (current != null && numbers != null) numbers.pageOf(current.ref) else null
    var text by remember { mutableStateOf(TextFieldValue()) }
    var wrong by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val still = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(byPercent) {
        val start = if (byPercent) (session.progress * 100).roundToInt() else here
        val shown = start?.let(words::number).orEmpty()
        text = TextFieldValue(shown, TextRange(0, shown.length))
    }

    fun go() {
        val n = typedNumber(text.text)
        val ok = when {
            n == null -> false
            byPercent -> n in 0..100
            else -> numbers != null && n in 1..numbers.total
        }
        if (!ok) {
            wrong = true
            scope.launch {
                if (still) return@launch
                // Three swings of 4 dp.
                for (x in listOf(4f, -4f, 4f, -4f, 4f, -4f, 0f)) shake.animateTo(x, AkSprings.fade(45))
            }
            return
        }
        if (byPercent) session.goToProgress(n!! / 100.0) else session.goToPage(n!!)
        onDone()
    }

    Column(
        Modifier
            .width(290.dp)
            .glass(RoundedCornerShape(26.dp), GlassKind.TextCarrying)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AkText(stringResource(R.string.go_to_page), AkTheme.type.headline, Modifier.weight(1f).semantics { heading() }, maxLines = 2)
            SegmentedChoice(
                listOf(Segment(stringResource(R.string.unit_page)), Segment(stringResource(R.string.unit_percent))),
                percent,
                { percent = it },
                Modifier.width(136.dp),
                height = 32.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
        val name = stringResource(R.string.page_number_field)
        Row(
            Modifier.graphicsLayer { translationX = shake.value * density },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicTextField(
                text,
                {
                    if (it.text.length <= 7) {
                        if (it.text != text.text) wrong = false
                        text = it
                    }
                },
                Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name },
                textStyle = AkTheme.type.title2.copy(color = c.t1),
                cursorBrush = SolidColor(c.accent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
                decorationBox = { field ->
                    Box(
                        Modifier.height(52.dp).background(c.fill3, RoundedCornerShape(16.dp)).border(2.dp, c.accent, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { field() }
                },
            )
            AkText(if (byPercent) "%" else numbers?.let { "/ " + words.number(it.total) }.orEmpty(), AkTheme.type.callout, color = c.t2)
        }
        val hint = when {
            wrong && byPercent -> words.of(R.string.go_wrong, 0, 100)
            wrong && numbers != null -> words.of(R.string.go_wrong, 1, numbers.total)
            byPercent -> words.of(R.string.go_hint_percent, words.number((session.progress * 100).roundToInt()))
            numbers == null || here == null -> stringResource(R.string.go_counting)
            else -> words.of(R.string.go_hint_page, words.number(here), words.number(numbers.total))
        }
        AkText(
            words.digits(hint),
            AkTheme.type.footnote,
            Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp).semantics { if (wrong) liveRegion = LiveRegionMode.Assertive },
            color = if (wrong) c.t1 else c.t2,
        )
        Row(Modifier.align(Alignment.End).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AkButton(stringResource(R.string.cancel), onDone, primary = false)
            AkButton(stringResource(R.string.go), { go() })
        }
    }
}

/** What the reader knows about the book, from the More menu. */
@Composable
internal fun DetailsSheet(row: BookEntity, words: ReaderWords, onClose: () -> Unit) {
    val context = LocalContext.current
    Sheet(stringResource(R.string.book_details), 0.62f, onClose) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            AkText(row.displayTitle, AkTheme.type.title3, Modifier.padding(horizontal = 4.dp))
            if (row.authorList.isNotEmpty()) {
                AkText(row.authorList.joinToString(", "), AkTheme.type.subhead, Modifier.padding(horizontal = 4.dp, vertical = 2.dp), color = AkTheme.colors.t2)
            }
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().background(AkTheme.colors.fill3, RoundedCornerShape(20.dp))) {
                Fact(stringResource(R.string.detail_format), row.format.uppercase(), first = true)
                row.pages?.let { Fact(stringResource(R.string.detail_pages), words.number(it)) }
                Fact(stringResource(R.string.detail_size), words.digits(Formatter.formatShortFileSize(context, row.size)))
                Fact(stringResource(R.string.detail_folder), row.folder)
                Fact(stringResource(R.string.detail_file), row.name)
            }
        }
    }
}

@Composable
private fun Fact(name: String, value: String, first: Boolean = false) {
    Column {
        if (!first) Hairline()
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AkText(name, AkTheme.type.body)
            AkText(value, AkTheme.type.subhead.copy(textAlign = TextAlign.End), Modifier.weight(1f), color = AkTheme.colors.t2, maxLines = 3)
        }
    }
}

/** The dimmed ground behind a sheet; a tap on it closes the sheet. */
@Composable
internal fun Scrim(visible: Boolean, dark: Boolean, onTap: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(AkSprings.fade()), exit = fadeOut(AkSprings.fade())) {
        val ground = if (dark) AkTheme.colors.scrim else Color.Transparent
        Box(Modifier.fillMaxSize().background(ground).pointerInput(Unit) { detectTapGestures { onTap() } })
    }
}
