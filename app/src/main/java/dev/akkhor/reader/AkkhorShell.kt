package dev.akkhor.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassBackdrop
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.TabBarRow
import dev.akkhor.reader.design.TabItem
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.library.ArchiveScreen
import dev.akkhor.reader.library.LibraryScreen
import dev.akkhor.reader.library.LibrarySearchField
import dev.akkhor.reader.notes.NotesScreen
import dev.akkhor.reader.onboarding.OnboardingFlow
import dev.akkhor.reader.reader.ReaderScreen
import dev.akkhor.reader.settings.SettingsScreen
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import dev.akkhor.reader.design.R as DesignR

/**
 * The app shell (A1): four top-level screens under one glass backdrop,
 * the tab bar and the search button, dark or light as the phone is, in
 * the interface language. Back on another tab returns to the Library.
 */
@Composable
fun AkkhorShell(
    app: AkkhorApplication,
    showSplashMark: Boolean,
    onLanguage: (String) -> Unit,
) {
    val context = LocalContext.current
    val language = AppLanguage.current(context)
    val engine by produceState<EngineStatus?>(null) { value = app.engine.await() }
    val settingsStore = remember(context) { Settings(context) }
    val startup by produceState<AppSettings?>(null) { value = app.startup.await() }
    AkTheme(indic = AppLanguage.isIndic(language), language = language) {
        val first = startup
        if (first == null) {
            Box(Modifier.fillMaxSize().background(SplashGround))
            return@AkTheme
        }
        // Live, so finishing onboarding (or a later reset) shows at once.
        val settings by remember(settingsStore) { settingsStore.flow }.collectAsState(initial = first)
        val scope = rememberCoroutineScope()
        if (!settings.onboardingDone) {
            OnboardingFlow(
                language = language,
                languages = AppLanguage.supported,
                onLanguage = onLanguage,
                onDone = { scope.launch { settingsStore.setOnboardingDone(true) } },
            )
            var markShown by remember { mutableStateOf(showSplashMark) }
            if (markShown) SplashExit(onDone = { markShown = false })
            return@AkTheme
        }
        // The book being read; kept across a rotation and a killed process (the reader opens it at its saved place).
        var openBook by rememberSaveable { mutableStateOf<Long?>(null) }
        // The rest of the shell as it was when a book opened: its tab, an
        // open search, how far the Library was scrolled.
        val home = rememberSaveableStateHolder()
        var tab by rememberSaveable { mutableIntStateOf(0) }
        // L08: the search button turns into a field over the Library; null when closed.
        var query by rememberSaveable { mutableStateOf<String?>(null) }
        var markShown by remember { mutableStateOf(showSplashMark) }
        openBook?.let { id ->
            ReaderScreen(
                bookId = id,
                language = language,
                onClose = { openBook = null },
                onOpenBook = { openBook = it },
            )
            return@AkTheme
        }
        // A Library sheet covers the bottom; the tab bar steps aside meanwhile.
        var sheetOpen by remember { mutableStateOf(false) }
        BackHandler(enabled = tab != 0 && query == null) { tab = 0 }
        BackHandler(enabled = query != null) { query = null }
        val tabs = listOf(
            TabItem(stringResource(R.string.tab_library), AkIcons.Library),
            TabItem(stringResource(R.string.tab_archive), AkIcons.Archive),
            TabItem(stringResource(R.string.tab_notes), AkIcons.Notes),
            TabItem(stringResource(R.string.tab_settings), AkIcons.Settings),
        )
        // Content ends clear of the tab bar: 62 dp bar, 8 dp above the
        // gesture area, 16 dp of air.
        val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(bottom = nav + 86.dp)

        home.SaveableStateProvider("home") {
            Box(Modifier.fillMaxSize()) {
                GlassBackdrop(
                    modifier = Modifier.fillMaxSize(),
                    overlay = {
                        val q = query
                        if (sheetOpen && tab == 0) {
                            // Nothing: the sheet has the bottom of the screen.
                        } else if (q != null) {
                            LibrarySearchField(
                                query = q,
                                onQuery = { query = it },
                                onClose = { query = null },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .imePadding(),
                            )
                        } else TabBarRow(
                            tabs = tabs,
                            selected = tab,
                            onSelect = { tab = it },
                            searchLabel = stringResource(R.string.search_label),
                            onSearch = {
                                tab = 0
                                query = ""
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .navigationBarsPadding(),
                        )
                    },
                ) {
                    Crossfade(targetState = tab, animationSpec = AkSprings.fade(), label = "tab") { t ->
                        when (t) {
                            0 -> LibraryScreen(
                                tabs[0].label,
                                contentPadding,
                                language,
                                onOpenBook = { openBook = it.id },
                                query = query,
                                onQuery = { query = it },
                                onSheet = { sheetOpen = it },
                            )
                            1 -> ArchiveScreen(tabs[1].label, contentPadding)
                            2 -> NotesScreen(tabs[2].label, contentPadding)
                            else -> SettingsScreen(
                                title = tabs[3].label,
                                contentPadding = contentPadding,
                                language = language,
                                languages = AppLanguage.supported,
                                onLanguage = onLanguage,
                                appVersion = BuildConfig.VERSION_NAME,
                                engineVersion = (engine as? EngineStatus.Ready)?.version,
                                engineChecked = engine != null,
                            )
                        }
                    }
                }
                if (markShown) SplashExit(onDone = { markShown = false })
            }
        }
    }
}

/**
 * O01 exit: the system splash is gone and this frame shows the same mark
 * in its 160 dp circle; the circle opens into the mark's rounded square
 * as it settles to 112 dp, then the splash fades into the shell. With
 * Remove animations it only fades.
 */
@Composable
private fun SplashExit(onDone: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val corner = remember { Animatable(50f) }
    val side = remember { Animatable(160f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            coroutineScope {
                launch { corner.animateTo(26f, AkSprings.Hero.spec()) }
                launch { side.animateTo(112f, AkSprings.Hero.spec()) }
            }
        }
        alpha.animateTo(0f, AkSprings.fade(200))
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(SplashGround)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(DesignR.drawable.akkhor_mark),
            contentDescription = null,
            modifier = Modifier
                .size(side.value.dp)
                .clip(RoundedCornerShape((side.value * corner.value / 100f).dp)),
        )
    }
}

/** O01 ground, the same as the system splash. */
private val SplashGround = Color(0xFF131316)
