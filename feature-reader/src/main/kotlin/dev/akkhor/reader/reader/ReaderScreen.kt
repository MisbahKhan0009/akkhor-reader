package dev.akkhor.reader.reader

import android.content.pm.ActivityInfo
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassBackdrop
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.ReaderTheme
import dev.akkhor.reader.engine.BookFormat
import dev.akkhor.reader.reader.logic.Chapter
import dev.akkhor.reader.reader.logic.Move
import dev.akkhor.reader.reader.logic.PageTurnStyle
import dev.akkhor.reader.reader.logic.TapZone
import dev.akkhor.reader.reader.logic.Turn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What is open over the page. */
private enum class Panel { NONE, CONTENTS, APPEARANCE, MORE, GO_TO, DETAILS }

/**
 * The reader (R01 to R11) for one row of the library. [onClose] goes back
 * to the Library and [onOpenBook] to another book (the end card).
 */
@Composable
fun ReaderScreen(
    bookId: Long,
    language: String,
    onClose: () -> Unit,
    onOpenBook: (Long) -> Unit,
) {
    val activity = LocalActivity.current as ComponentActivity
    val dark = isSystemInDarkTheme()
    val holder = remember(activity) { ViewModelProvider(activity)[ReaderHolder::class.java] }
    val session = remember(holder, bookId) { holder.session(activity, bookId, dark) }
    SideEffect { session.setDark(dark) }
    val words = rememberWords(language)
    val close = {
        holder.close()
        onClose()
    }
    val open = { book: BookEntity ->
        holder.close()
        onOpenBook(book.id)
    }

    // The place is written when the app leaves the screen; caches go when the phone is short of memory.
    DisposableEffect(activity, session) {
        val stop = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) session.save() }
        val trim = Consumer<Int> { session.trim() }
        activity.lifecycle.addObserver(stop)
        activity.addOnTrimMemoryListener(trim)
        onDispose {
            activity.lifecycle.removeObserver(stop)
            activity.removeOnTrimMemoryListener(trim)
        }
    }

    BackHandler { close() }
    when (val stage = session.stage) {
        // Nothing to look at for a moment, on the page's own colour: no spinner (R10).
        Stage.Opening -> Box(Modifier.fillMaxSize().background(session.theme.page)) { FrameProbe(session) }
        is Stage.Password -> {
            FrameProbe(session)
            PasswordPanel(session.row, stage, session::enterPassword, close)
        }
        is Stage.Failed -> {
            var noFiles by remember { mutableStateOf(false) }
            CannotOpen(
                session.row,
                stage.problem,
                onBack = close,
                onFolder = { session.row?.let { noFiles = !showInFolder(activity, it) } },
                onRemove = {
                    session.removeFromLibrary()
                    close()
                },
            )
            if (noFiles) {
                Box(Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.BottomCenter) {
                    GlassPill(stringResource(R.string.no_files_app), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        }
        Stage.Ready -> ReaderTheme(session.shot?.theme ?: session.theme, dense = session.pageView) {
            OpenBook(session, words, activity, close, open)
        }
    }
}

/** Tells the session how large the window is, before the first page and after a rotation. */
@Composable
private fun FrameProbe(session: ReaderSession) {
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val frame = ReaderFrame(constraints.maxWidth, constraints.maxHeight, density.density, top, bottom)
        LaunchedEffect(session, frame) { session.setFrame(frame) }
    }
}

@Composable
private fun OpenBook(
    session: ReaderSession,
    words: ReaderWords,
    activity: ComponentActivity,
    onClose: () -> Unit,
    onOpenBook: (BookEntity) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val still = LocalReduceMotion.current
    val look = session.look
    val scrollMode = look.turn == PageTurnStyle.SCROLL && !session.pageView

    val slide = remember(session) { PageSlide(scope) }
    val zoom = remember(session) { PageZoom(with(density) { 256.dp.roundToPx() }) }
    slide.scrolling = scrollMode
    SideEffect {
        session.onMove = { move ->
            if (move != Move.NONE) zoom.reset()
            slide.moved(move)
        }
        if (slide.style != TurnStyle.CUT) slide.style = if (still) TurnStyle.FADE else TurnStyle.SLIDE
    }

    var controls by rememberSaveable(session.bookId) { mutableStateOf(false) }
    var panel by rememberSaveable(session.bookId) { mutableStateOf(Panel.NONE) }
    var scrub by remember { mutableStateOf<Double?>(null) }
    var holding by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var said by remember { mutableStateOf(0) }
    fun say(text: String) {
        said++
        message = text to said
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(4000)
            message = null
        }
    }
    val later = stringResource(R.string.coming_later)
    val scan = stringResource(R.string.reflow_scan)
    val noFiles = stringResource(R.string.no_files_app)

    // The tip, once per install; then the controls for a moment on a book's first open (R10).
    val store = remember(context) { Settings(context) }
    val settings by remember(store) { store.flow }.collectAsState(initial = null)
    val tip = settings?.readerTipShown == false && session.shot != null
    LaunchedEffect(session, tip, settings != null, session.shot != null) {
        if (session.firstOpen && settings != null && session.shot != null && !tip) {
            controls = true
            delay(2500)
            // Still the greeting, not something the reader opened since.
            if (session.firstOpen && panel == Panel.NONE && scrub == null) controls = false
            session.greeted()
        }
    }

    // Appearance hides the controls and shows the page as it will be read (S05).
    val shown = (controls || session.ended) && panel != Panel.APPEARANCE
    val fraction = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(shown) {
        val to = if (shown) 1f else 0f
        if (still) fraction.snapTo(to) else fraction.animateTo(to, AkSprings.Gentle.spec())
    }
    val chromeUp by remember { derivedStateOf { fraction.value > 0.01f } }

    BackHandler(enabled = panel != Panel.NONE) { panel = Panel.NONE }
    BackHandler(enabled = panel == Panel.NONE && zoom.state != null) { zoom.reset() }

    // Rotation lock, and the status bar's icons against the page.
    DisposableEffect(look.lockRotation) {
        activity.requestedOrientation = if (look.lockRotation) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    val darkPage = AkTheme.colors.isDark
    DisposableEffect(darkPage) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val before = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = !darkPage
        bars.isAppearanceLightNavigationBars = !darkPage
        onDispose {
            bars.isAppearanceLightStatusBars = before.first
            bars.isAppearanceLightNavigationBars = before.second
        }
    }

    // Volume keys turn pages, except while TalkBack uses them.
    val focus = remember { FocusRequester() }
    val access = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    LaunchedEffect(panel) { if (panel == Panel.NONE) runCatching { focus.requestFocus() } }

    val current = session.shot?.window?.current
    val place = current?.let { words.place(session, it.ref, session.progress) }.orEmpty()
    val turnLabel = listOf(stringResource(R.string.previous_page), stringResource(R.string.next_page), stringResource(R.string.show_controls))
    val title = session.row?.displayTitle.orEmpty()
    // Behind an open panel or the tip nothing is there for TalkBack.
    val covered = panel != Panel.NONE || tip
    val hidden = if (covered) Modifier.clearAndSetSemantics { } else Modifier

    GlassBackdrop(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                val by = when (event.key) {
                    Key.VolumeDown, Key.PageDown, Key.DirectionRight -> 1
                    Key.VolumeUp, Key.PageUp, Key.DirectionLeft -> -1
                    else -> return@onPreviewKeyEvent false
                }
                if (panel != Panel.NONE || access?.isTouchExplorationEnabled == true) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) session.turn(by)
                true
            }
            .focusRequester(focus)
            .focusable(),
        background = AkTheme.colors.bg,
        overlay = {
            FrameProbe(session)
            val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
            val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
            if (current != null && current.size == null) {
                AkText(stringResource(R.string.page_unreadable), AkTheme.type.body, Modifier.align(Alignment.Center), color = AkTheme.colors.t2)
            }
            if (current != null) Foot(session, words, scrollMode, hidden) { 1f - fraction.value }
            if (chromeUp && current != null) {
                Controls(
                    hidden = hidden,
                    session = session,
                    words = words,
                    title = title,
                    subtitle = subtitle(session, words, zoom),
                    place = place,
                    fraction = { fraction.value },
                    scrub = scrub,
                    holding = holding,
                    moreOpen = panel == Panel.MORE || panel == Panel.GO_TO,
                    onScrub = { scrub = it },
                    onRelease = { p, chapter ->
                        scrub = null
                        if (chapter != null) session.goToChapter(chapter) else session.goToProgress(p)
                    },
                    onScrubCancel = { scrub = null },
                    onTurn = { by, held ->
                        slide.style = if (held) TurnStyle.CUT else if (still) TurnStyle.FADE else TurnStyle.SLIDE
                        session.turn(by) == Turn.MOVED
                    },
                    onHold = { held ->
                        holding = held
                        if (!held) slide.style = if (still) TurnStyle.FADE else TurnStyle.SLIDE
                    },
                    onBack = onClose,
                    onReflow = { on ->
                        when {
                            on == look.reflow -> Unit
                            on && !session.canReflow -> say(scan)
                            else -> session.changeLook(look.copy(reflow = on))
                        }
                    },
                    onLater = { say(later) },
                    onMore = { panel = if (panel == Panel.MORE) Panel.NONE else Panel.MORE },
                    onContents = { panel = Panel.CONTENTS },
                    onAppearance = { panel = Panel.APPEARANCE },
                )
            }
            if (session.ended && session.row != null) {
                EndCard(
                    session.row!!,
                    session.nextBook,
                    words,
                    onFinished = session::setFinished,
                    onNext = onOpenBook,
                    onLibrary = onClose,
                    onAgain = session::startAgain,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 28.dp, end = 54.dp, bottom = bottom + 96.dp),
                )
            }
            session.backPoint?.let { point ->
                LaunchedEffect(point.id) {
                    delay(6000)
                    session.dropBackPoint(point.id)
                }
                if (panel == Panel.NONE && !session.ended && scrub == null) {
                    val n = session.count?.numbers
                    GlassPill(
                        if (n == null) words.of(R.string.back_to_percent, words.number((point.progress * 100).roundToInt())) else words.of(R.string.back_to_page, words.number(n.pageOf(point.ref))),
                        Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 84.dp),
                        onClick = session::goBack,
                    )
                }
            }
            Scrim(panel == Panel.CONTENTS || panel == Panel.GO_TO || panel == Panel.DETAILS, dark = true) { panel = Panel.NONE }
            Scrim(panel == Panel.MORE || panel == Panel.APPEARANCE, dark = false) { panel = Panel.NONE }
            Grow(panel == Panel.CONTENTS, 0.28f, 1f, Modifier.align(Alignment.BottomCenter)) {
                ContentsSheet(session, words, onPick = {
                    panel = Panel.NONE
                    controls = false
                    session.goToChapter(it)
                }) { panel = Panel.NONE }
            }
            Grow(panel == Panel.APPEARANCE, 0.42f, 1f, Modifier.align(Alignment.BottomCenter)) {
                AppearanceSheet(session, words) { panel = Panel.NONE }
            }
            Grow(panel == Panel.DETAILS, 0.9f, 0f, Modifier.align(Alignment.BottomCenter)) {
                session.row?.let { DetailsSheet(it, words) { panel = Panel.NONE } }
            }
            val corner = Modifier.align(Alignment.TopEnd).padding(top = top + 64.dp, end = 16.dp)
            Grow(panel == Panel.MORE, 0.92f, 0f, corner, menu = true) {
                MoreMenu(
                    session,
                    onGoTo = { panel = Panel.GO_TO },
                    onDetails = { panel = Panel.DETAILS },
                    onFolder = {
                        panel = Panel.NONE
                        session.row?.let { if (!showInFolder(activity, it)) say(noFiles) }
                    },
                ) { panel = Panel.NONE }
            }
            Grow(panel == Panel.GO_TO, 0.92f, 0f, corner.imePadding(), menu = true) {
                GoToPanel(session, words) { panel = Panel.NONE }
            }
            AnimatedVisibility(tip, enter = fadeIn(AkSprings.fade()), exit = fadeOut(AkSprings.fade())) {
                TapTip(onDone = { scope.launch { store.setReaderTipShown(true) } })
            }
            message?.let { (text, _) ->
                GlassPill(
                    text,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = bottom + 84.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        },
    ) {
        val reading = if (place.isEmpty()) title else "$title, $place"
        PageCanvas(
            session,
            slide,
            zoom,
            scrollMode,
            controls = { fraction.value },
            onTap = { zone ->
                session.greeted()
                when {
                    session.ended -> session.turn(-1)
                    // With the controls up, or a page zoomed in, a tap is for the controls.
                    zoom.state != null -> controls = !controls
                    zone == TapZone.CENTRE -> controls = !controls
                    zone == TapZone.NEXT -> session.turn(1)
                    else -> session.turn(-1)
                }
            },
            onPinch = { controls = false },
            onPastEnd = { session.turn(1) },
            modifier = if (covered) hidden else Modifier.semantics {
                contentDescription = reading
                onClick(turnLabel[2]) {
                    controls = !controls
                    true
                }
                customActions = listOf(
                    CustomAccessibilityAction(turnLabel[1]) { session.turn(1) != Turn.AT_END },
                    CustomAccessibilityAction(turnLabel[0]) { session.turn(-1) != Turn.AT_START },
                )
            },
        )
    }
}

@Composable
private fun subtitle(session: ReaderSession, words: ReaderWords, zoom: PageZoom): String {
    val at = session.shot?.window?.current ?: return ""
    if (!session.pageView) return words.subtitle(session, at.ref, session.progress)
    val page = words.place(session, at.ref, session.progress)
    val z = zoom.state ?: return page
    return page + " · " + words.of(R.string.percent, words.number((z.scale * 100).roundToInt()))
}

/** The foot of the immersive page (R01): the thin place line at the right edge and the page number. */
@Composable
private fun BoxScope.Foot(session: ReaderSession, words: ReaderWords, scrollMode: Boolean, hidden: Modifier, alpha: () -> Float) {
    val c = AkTheme.colors
    val density = LocalDensity.current
    val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val at = session.shot?.window?.current ?: return
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
            .drawBehind {
                if (session.pageView) return@drawBehind
                val x = size.width - 7.dp.toPx()
                val from = (top + 118.dp).toPx()
                val height = size.height - (bottom + 96.dp).toPx() - from
                drawRoundRect(c.fill1, Offset(x, from), Size(3.dp.toPx(), height), CornerRadius(1.5.dp.toPx()))
                drawRoundRect(
                    c.t2,
                    Offset(x, from + (height - 18.dp.toPx()) * session.progress.toFloat()),
                    Size(3.dp.toPx(), 18.dp.toPx()),
                    CornerRadius(1.5.dp.toPx()),
                )
            },
    )
    val foot = words.footer(session, at.ref, session.progress)
    // A tall page of a PDF reaches down here; its own number is on it.
    if (foot != null && !session.pageView && !scrollMode) {
        AkText(
            foot,
            AkTheme.type.caption,
            hidden.align(Alignment.BottomCenter).padding(bottom = (bottom - 2.dp).coerceAtLeast(6.dp)).graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) },
            color = c.t2,
            maxLines = 1,
        )
    }
}

/** R02, R03, R09: the bars, the side bar with its bubble, and the veil under them while the place moves. */
@Composable
private fun BoxScope.Controls(
    /** Takes the bars from TalkBack while a panel is over them. */
    hidden: Modifier,
    session: ReaderSession,
    words: ReaderWords,
    title: String,
    subtitle: String,
    place: String,
    fraction: () -> Float,
    scrub: Double?,
    holding: Boolean,
    moreOpen: Boolean,
    onScrub: (Double) -> Unit,
    onRelease: (Double, Chapter?) -> Unit,
    onScrubCancel: () -> Unit,
    onTurn: (Int, Boolean) -> Boolean,
    onHold: (Boolean) -> Unit,
    onBack: () -> Unit,
    onReflow: (Boolean) -> Unit,
    onLater: () -> Unit,
    onMore: () -> Unit,
    onContents: () -> Unit,
    onAppearance: () -> Unit,
) {
    val density = LocalDensity.current
    val c = AkTheme.colors
    val top = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    if (session.shot?.window?.current == null) return
    val progress = if (session.ended) 1.0 else session.progress
    val moving = scrub != null || holding
    val fade = Modifier.graphicsLayer { alpha = fraction().coerceIn(0f, 1f) }

    // The page's own colour behind the top row, so words that slide under it fade out.
    Box(
        Modifier.fillMaxSize().then(fade).drawBehind {
            val end = (top + 80.dp).toPx()
            val ground = if (session.pageView) session.theme.pageViewGround else c.bg
            drawRect(Brush.verticalGradient(0f to ground, 0.75f to ground.copy(alpha = 0.92f), 1f to ground.copy(alpha = 0f), startY = 0f, endY = end), size = size.copy(height = end))
        },
    )
    AnimatedVisibility(moving, enter = fadeIn(AkSprings.fade()), exit = fadeOut(AkSprings.fade())) {
        Box(Modifier.fillMaxSize().background(c.bg.copy(alpha = 0.8f)))
    }
    ReaderTopBar(
        title = title,
        subtitle = subtitle,
        reflow = if (session.format == BookFormat.PDF) session.look.reflow else null,
        canReflow = session.canReflow,
        moreOpen = moreOpen,
        onBack = onBack,
        onReflow = onReflow,
        onLater = onLater,
        onMore = onMore,
        modifier = hidden.align(Alignment.TopCenter).padding(top = top + 8.dp).then(fade),
    )
    BoxWithConstraints(
        hidden
            .align(Alignment.TopEnd)
            .padding(top = top + 118.dp, bottom = bottom + 96.dp, end = 10.dp)
            .graphicsLayer {
                alpha = fraction().coerceIn(0f, 1f)
                translationX = (1f - fraction()) * 46.dp.toPx()
            },
        contentAlignment = Alignment.TopEnd,
    ) {
        SideBar(
            session.chapters,
            progress,
            scrub,
            label = stringResource(R.string.position_in_book),
            spoken = listOfNotNull(place, session.chapters.chapterAt(progress)?.title?.takeIf { it.isNotEmpty() }).joinToString(", "),
            onScrub = onScrub,
            onRelease = onRelease,
            onCancel = onScrubCancel,
        )
        if (moving) {
            val p = scrub ?: progress
            val y = BAR_END.dp + (maxHeight - BAR_END.dp * 2) * p.toFloat() - 30.dp
            PlaceBubble(
                if (scrub != null) words.placeAt(session, p) else place,
                session.chapters.chapterAt(p)?.title,
                Modifier.offset(x = if (scrub != null) (-72).dp else (-44).dp, y = y.coerceAtLeast(0.dp)),
            )
        }
    }
    ReaderBottomBar(
        canGoBack = session.shot?.window?.atStart != true || session.ended,
        canGoOn = !session.ended,
        words = words,
        onTurn = onTurn,
        onHold = onHold,
        onContents = onContents,
        onAppearance = onAppearance,
        onLater = onLater,
        modifier = hidden.align(Alignment.BottomCenter).padding(bottom = bottom + 8.dp).then(fade),
    )
}
