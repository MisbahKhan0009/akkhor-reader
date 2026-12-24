package dev.akkhor.reader.reader

import android.graphics.BitmapFactory
import android.text.format.Formatter
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.covers.Covers
import dev.akkhor.reader.data.covers.PlaceholderCover
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassIconButton
import dev.akkhor.reader.design.GlassKind
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.ReaderIcons
import dev.akkhor.reader.design.SwitchKnob
import dev.akkhor.reader.design.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** The cover the Library made for [row], or the one the app draws when it has none; null before that. */
@Composable
private fun coverOf(row: BookEntity?): ImageBitmap? {
    val context = LocalContext.current
    val name = row?.coverFile
    val cover by produceState<ImageBitmap?>(null, row?.id, name) {
        value = when {
            row == null || name == null -> null
            name == Covers.NONE -> withContext(Dispatchers.Default) {
                PlaceholderCover.draw(row.displayTitle, row.authorList.firstOrNull(), row.format, card = false).asImageBitmap()
            }
            else -> withContext(Dispatchers.IO) {
                Covers.file(context, name).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
            }
        }
    }
    return cover
}

/** X02: the file cannot be opened; why, in words, and what helps. */
@Composable
internal fun CannotOpen(row: BookEntity?, problem: OpenProblem, onBack: () -> Unit, onFolder: () -> Unit, onRemove: () -> Unit) {
    val c = AkTheme.colors
    val context = LocalContext.current
    val why = when (problem) {
        OpenProblem.DAMAGED -> R.string.why_damaged
        OpenProblem.GONE -> R.string.why_gone
        OpenProblem.NO_ACCESS -> R.string.why_no_access
        OpenProblem.PROTECTED -> R.string.why_protected
        OpenProblem.UNSUPPORTED -> R.string.why_unsupported
        OpenProblem.ENGINE -> R.string.why_engine
    }
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(52.dp))
            val cover = coverOf(row)
            Box(
                Modifier.size(150.dp, 225.dp).clip(RoundedCornerShape(6.dp)).background(c.bg2).border(1.dp, c.separator, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    Image(cover, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    AkText(row?.format.orEmpty().uppercase(), AkTheme.type.title3, color = c.t3)
                }
            }
            Spacer(Modifier.height(24.dp))
            AkText(stringResource(R.string.cannot_open), AkTheme.type.title2.copy(textAlign = TextAlign.Center), Modifier.semantics { heading() })
            AkText(stringResource(why), AkTheme.type.subhead.copy(textAlign = TextAlign.Center), Modifier.padding(top = 10.dp, start = 8.dp, end = 8.dp), color = c.t2)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), floating = false)) {
                if (row != null) {
                    FactRow(ReaderIcons.Folder, row.name, row.folder + " · " + Formatter.formatShortFileSize(context, row.size))
                }
                if (problem == OpenProblem.DAMAGED) {
                    Hairline(Modifier.padding(start = 42.dp))
                    FactRow(ReaderIcons.FreshCopy, stringResource(R.string.fresh_copy), stringResource(R.string.fresh_copy_how))
                }
            }
            Spacer(Modifier.height(16.dp))
            if (row != null) {
                AkButton(stringResource(R.string.show_in_folder), onFolder, Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                AkButton(stringResource(R.string.remove_from_library), onRemove, Modifier.fillMaxWidth(), primary = false)
                AkText(
                    stringResource(R.string.remove_note),
                    AkTheme.type.footnote.copy(textAlign = TextAlign.Center),
                    Modifier.padding(vertical = 14.dp, horizontal = 12.dp),
                    color = c.t2,
                )
            }
        }
        GlassIconButton(AkIcons.ChevronLeft, stringResource(R.string.back_to_library), onBack, Modifier.statusBarsPadding().padding(start = 16.dp, top = 8.dp))
    }
}

@Composable
private fun FactRow(icon: ImageVector, title: String, line: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(30.dp).background(AkTheme.colors.fill1, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            AkIcon(icon, AkTheme.colors.t1, size = 20.dp)
        }
        Column(Modifier.weight(1f)) {
            AkText(title, AkTheme.type.body, maxLines = 2)
            AkText(line, AkTheme.type.footnote, color = AkTheme.colors.t2, maxLines = 2)
        }
    }
}

/**
 * X10: the password of a locked PDF, on the keyboard. A wrong one shakes
 * the panel once and says so calmly: no red, no limit.
 */
@Composable
internal fun PasswordPanel(row: BookEntity?, stage: Stage.Password, onOpen: (String, Boolean) -> Unit, onCancel: () -> Unit) {
    val c = AkTheme.colors
    // Not saveable: a password has no place in the saved state the system writes.
    val field = remember { TextFieldState() }
    var seen by rememberSaveable { mutableStateOf(false) }
    var keep by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val shake = remember { Animatable(0f) }
    val still = LocalReduceMotion.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(stage.tries) {
        if (stage.tries == 0 || still) return@LaunchedEffect
        for (x in listOf(8f, -8f, 5f, -5f, 0f)) shake.animateTo(x, AkSprings.fade(55))
    }
    val title = stringResource(R.string.password_needed)
    val open = { onOpen(field.text.toString(), keep) }
    Box(Modifier.fillMaxSize().background(c.bg).imePadding(), contentAlignment = Alignment.BottomCenter) {
        GlassIconButton(
            AkIcons.ChevronLeft,
            stringResource(R.string.back_to_library),
            onCancel,
            Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 16.dp, top = 8.dp),
        )
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(8.dp)
                .graphicsLayer { translationX = shake.value * density }
                .fillMaxWidth()
                .glass(RoundedCornerShape(30.dp), GlassKind.TextCarrying)
                .verticalScroll(rememberScrollState())
                .semantics { paneTitle = title }
                .padding(horizontal = 16.dp, vertical = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                Box(Modifier.size(40.dp, 60.dp).background(c.bg3, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                    AkIcon(ReaderIcons.Lock, c.t2, size = 20.dp)
                }
                Column {
                    AkText(title, AkTheme.type.headline, Modifier.semantics { heading() })
                    if (row != null) AkText(row.name + " · " + row.folder, AkTheme.type.footnote, color = c.t2, maxLines = 1)
                }
            }
            AkText(stringResource(R.string.password_body), AkTheme.type.subhead, Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp), color = c.t2)
            val name = stringResource(R.string.password)
            Row(
                Modifier.padding(top = 14.dp).fillMaxWidth().height(52.dp).background(c.fill1, RoundedCornerShape(16.dp)).border(2.dp, c.accent, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicSecureTextField(
                    field,
                    Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = name },
                    textStyle = AkTheme.type.title3.copy(color = c.t1),
                    cursorBrush = SolidColor(c.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    onKeyboardAction = { open() },
                    textObfuscationMode = if (seen) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                )
                val eye = stringResource(if (seen) R.string.hide_password else R.string.show_password)
                Box(
                    Modifier
                        .size(44.dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { seen = !seen }
                        .semantics { contentDescription = eye },
                    contentAlignment = Alignment.Center,
                ) { AkIcon(ReaderIcons.Eye, if (seen) c.accentInk else c.t2) }
            }
            if (stage.tries > 0) {
                Row(
                    Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AkIcon(ReaderIcons.Info, c.t2, size = 16.dp)
                    AkText(stringResource(R.string.password_wrong), AkTheme.type.footnote, color = c.t2)
                }
            }
            Row(
                Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .toggleable(keep, remember { MutableInteractionSource() }, indication = null, role = Role.Switch) { keep = it }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    AkText(stringResource(R.string.password_remember), AkTheme.type.body)
                    AkText(stringResource(R.string.password_remember_how), AkTheme.type.footnote, color = c.t2)
                }
                SwitchKnob(keep)
            }
            Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AkButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f), primary = false)
                AkButton(stringResource(R.string.open), open, Modifier.weight(1f), enabled = !stage.checking && field.text.isNotEmpty())
            }
        }
    }
}

/** The tap-zone tip (R10), once per install. */
@Composable
internal fun TapTip(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val c = AkTheme.colors
    val title = stringResource(R.string.tip_title)
    Box(
        modifier
            .fillMaxSize()
            // Opaque: no words of the page behind the words of the tip.
            .background(c.bg)
            .pointerInput(Unit) { detectTapGestures { } }
            .semantics { paneTitle = title }
            .drawBehind {
                val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
                for (part in listOf(0.28f, 0.72f)) {
                    val x = size.width * part
                    drawLine(c.t2.copy(alpha = 0.55f), Offset(x, size.height * 0.16f), Offset(x, size.height * 0.68f), 1.5.dp.toPx(), pathEffect = dash)
                }
            },
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight(0.84f), verticalAlignment = Alignment.CenterVertically) {
            Zone(AkIcons.ChevronLeft, stringResource(R.string.previous_page), Modifier.weight(0.28f))
            Zone(ReaderIcons.TapCentre, stringResource(R.string.show_controls), Modifier.weight(0.44f))
            Zone(AkIcons.ChevronRight, stringResource(R.string.next_page), Modifier.weight(0.28f))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 28.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AkText(stringResource(R.string.tip_body), AkTheme.type.subhead.copy(textAlign = TextAlign.Center))
            AkButton(stringResource(R.string.got_it), onDone, Modifier.width(160.dp))
        }
    }
}

@Composable
private fun Zone(icon: ImageVector, text: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AkIcon(icon, AkTheme.colors.t1)
        AkText(text, AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center))
    }
}

/** The end of the book (R11): finished, with the switch to undo it, and the next unfinished book of the folder. */
@Composable
internal fun EndCard(
    row: BookEntity,
    next: BookEntity?,
    words: ReaderWords,
    onFinished: (Boolean) -> Unit,
    onNext: (BookEntity) -> Unit,
    onLibrary: () -> Unit,
    onAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AkTheme.colors
    val finished = row.status == BookStatus.FINISHED
    val title = stringResource(R.string.the_end_of)
    Column(modifier.semantics { paneTitle = title }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(28.dp), GlassKind.TextCarrying)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).background(c.accentTint, CircleShape), contentAlignment = Alignment.Center) { AkIcon(AkIcons.Check, c.accentInk) }
                Column {
                    AkText(title, AkTheme.type.subhead, color = c.t2)
                    AkText(row.displayTitle, AkTheme.type.title3.copy(fontFamily = FontFamily.Serif), Modifier.semantics { heading() }, maxLines = 2)
                }
            }
            Spacer(Modifier.height(14.dp))
            Hairline()
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(finished, remember { MutableInteractionSource() }, indication = null, role = Role.Switch, onValueChange = onFinished)
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    AkText(stringResource(R.string.finished), AkTheme.type.subhead.copy(fontWeight = FontWeight.Medium))
                    val at = row.finishedAt
                    if (finished && at != null) {
                        val day = remember(at) { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at)) }
                        AkText(words.of(R.string.finished_on, words.digits(day)), AkTheme.type.footnote, color = c.t2)
                    }
                }
                SwitchKnob(finished)
            }
            if (next != null) {
                Hairline()
                AkText(
                    words.of(R.string.next_in, next.folder),
                    AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    Modifier.padding(top = 10.dp, bottom = 4.dp),
                    color = c.t2,
                    maxLines = 1,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { onNext(next) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val cover = coverOf(next)
                    Box(Modifier.size(34.dp, 51.dp).clip(RoundedCornerShape(4.dp)).background(c.fill1)) {
                        if (cover != null) Image(cover, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.weight(1f)) {
                        AkText(next.displayTitle, AkTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                        AkText(if (next.status == BookStatus.NEW || next.progress <= 0.0) next.format.uppercase() else next.format.uppercase() + " · " + words.percent(next.progress), AkTheme.type.footnote, color = c.t2)
                    }
                    AkIcon(AkIcons.ChevronRight, c.t3, size = 14.dp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AkButton(stringResource(R.string.back_to_library), onLibrary, Modifier.weight(1f))
            AkButton(stringResource(R.string.start_again), onAgain, Modifier.glass(RoundedCornerShape(25.dp), GlassKind.TextCarrying), primary = false)
        }
    }
}
