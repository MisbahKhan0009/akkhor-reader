package dev.akkhor.reader.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ChosenFolders
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.scan.StorageAccess
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.LocalReduceMotion
import dev.akkhor.reader.design.glass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.akkhor.reader.design.R as DesignR

/** The onboarding steps, in order. */
private enum class Step { WELCOME, ACCESS, SCANNING, READY }

/**
 * Onboarding (O02 to O05): the interface language, access to books, the
 * first scan, and the result. [language] is the interface language now;
 * [onLanguage] applies a new one at once (the screen re-renders in it).
 * [onDone] opens the Library and clears onboarding from the back stack;
 * it gets the number of books found (0 opens L07).
 */
@Composable
fun OnboardingFlow(
    language: String,
    languages: List<String>,
    onLanguage: (String) -> Unit,
    onDone: (books: Int) -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(Step.WELCOME) }
    val reduceMotion = LocalReduceMotion.current
    Box(Modifier.fillMaxSize().background(AkTheme.colors.bg)) {
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn(tween(if (reduceMotion) 150 else 280)) togetherWith fadeOut(tween(150)) },
            label = "onboarding",
        ) { s ->
            when (s) {
                Step.WELCOME -> Welcome(language, languages, onLanguage) { step = Step.ACCESS }
                Step.ACCESS -> Access { step = Step.SCANNING }
                Step.SCANNING -> Scanning { books -> if (books == 0) { onDone(0) } else { step = Step.READY } }
                Step.READY -> Ready(language, onDone)
            }
        }
    }
}

/** The column every step uses: content from the top, actions at the bottom. */
@Composable
private fun StepColumn(
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(48.dp))
            content()
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            actions()
        }
    }
}

@Composable
private fun Mark() {
    Image(
        painter = painterResource(DesignR.drawable.akkhor_mark),
        contentDescription = null,
        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)),
    )
}

@Composable
private fun Title(text: String) {
    AkText(text, AkTheme.type.title1, Modifier.padding(top = 24.dp).semantics { heading() })
}

@Composable
private fun Body(text: String) {
    AkText(text, AkTheme.type.body, Modifier.padding(top = 12.dp), color = AkTheme.colors.t2)
}

// --- O02 ---------------------------------------------------------------------

/** The language names, each in its own script. */
private fun nativeName(tag: String): String = when (tag) {
    "bn" -> "বাংলা"
    "hi" -> "हिन्दी"
    else -> "English"
}

/** The first letters and digits of each script, so a card shows how the app will look and claims nothing about the phone. */
private fun preview(tag: String): String = when (tag) {
    "bn" -> "ক খ গ · ১ ২ ৩"
    "hi" -> "क ख ग · १ २ ३"
    else -> "A B C · 1 2 3"
}

@Composable
private fun Welcome(language: String, languages: List<String>, onLanguage: (String) -> Unit, onContinue: () -> Unit) {
    StepColumn(actions = { AkButton(stringResource(R.string.onb_continue), onContinue, Modifier.fillMaxWidth()) }) {
        Mark()
        Title(stringResource(R.string.onb_welcome_title))
        Body(stringResource(R.string.onb_welcome_body))
        Spacer(Modifier.height(24.dp))
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            languages.forEach { tag -> LanguageCard(tag, tag == language) { onLanguage(tag) } }
        }
    }
}

@Composable
private fun LanguageCard(tag: String, selected: Boolean, onClick: () -> Unit) {
    val c = AkTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(c.accentTint, shape) else Modifier.glass(shape, floating = false))
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            AkText(nativeName(tag), AkTheme.type.headline, color = if (selected) c.accentInk else c.t1)
            AkText(preview(tag), AkTheme.type.subhead, color = c.t2)
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) c.accent else c.fill2),
        )
    }
}

// --- O03 ---------------------------------------------------------------------

/** Runs [onResume] each time the activity comes back to the front, and once at the start. */
@Composable
private fun OnResume(onResume: () -> Unit) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val current by rememberUpdatedState(onResume)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) current() }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
}

/**
 * O03: access to the whole phone, or chosen folders. Access is checked
 * when the screen comes back from the system's page: given there, the
 * scan starts by itself. Access given earlier only changes the first
 * button, so choosing folders stays possible.
 */
@Composable
private fun Access(onGranted: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Whether the person went to the system's page from here; it may outlive the activity.
    var asked by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var access by remember { mutableStateOf(StorageAccess.hasDeviceAccess(context)) }
    var started by remember { mutableStateOf(false) }
    val settings = remember(context) { Settings(context) }

    fun start(prepare: suspend () -> Unit) {
        // A second tap, or a resume right after a tap, starts nothing twice.
        if (started) return
        started = true
        scope.launch {
            prepare()
            Scans.start(context)
            onGranted()
        }
    }

    fun startDeviceScan() = start { settings.setScope(ScanScope.DEVICE) }

    OnResume {
        access = StorageAccess.hasDeviceAccess(context)
        if (asked) {
            asked = false
            denied = !access
            if (access) startDeviceScan()
        }
    }
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { given ->
        val ok = given[Manifest.permission.READ_EXTERNAL_STORAGE] == true
        access = ok
        if (ok) { startDeviceScan() } else { denied = true }
    }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            start {
                ChosenFolders.add(context, uri)
                // "Choose folders instead": only these are searched.
                settings.setScope(ScanScope.FOLDERS)
            }
        }
    }
    StepColumn(
        actions = {
            if (access) {
                AkButton(stringResource(R.string.onb_look_everywhere), { startDeviceScan() }, Modifier.fillMaxWidth())
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                AkButton(stringResource(R.string.onb_allow_all), {
                    asked = true
                    val intent = Intent(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.packageName))
                    runCatching { context.startActivity(intent) }
                        .onFailure { runCatching { context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
                }, Modifier.fillMaxWidth())
            } else {
                AkButton(stringResource(R.string.onb_allow_storage), { storage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)) }, Modifier.fillMaxWidth())
            }
            AkButton(stringResource(R.string.onb_choose_folders), { tree.launch(null) }, Modifier.fillMaxWidth(), primary = false)
        },
    ) {
        Mark()
        Title(stringResource(R.string.onb_access_title))
        Body(stringResource(R.string.onb_access_body))
        if (access) Body(stringResource(R.string.onb_access_given)) else if (denied) Body(stringResource(R.string.onb_access_denied))
    }
}

// --- O04 ---------------------------------------------------------------------

@Composable
private fun Scanning(onFinished: (books: Int) -> Unit) {
    val context = LocalContext.current
    val state by produceState(ScanState(running = true, finished = false, books = 0, folders = 0)) {
        var shown = ScanState(running = true, finished = false, books = 0, folders = 0)
        Scans.observe(context).collect { s ->
            // Counts only grow.
            shown = s.copy(books = maxOf(s.books, shown.books), folders = maxOf(s.folders, shown.folders))
            value = shown
        }
    }
    LaunchedEffect(state.running, state.finished) {
        if (!state.running && state.finished) {
            delay(600)
            onFinished(state.books)
        } else if (!state.running && !state.finished && state.books == 0) {
            // A failed or missing scan: nothing to wait for.
            delay(1500)
            onFinished(state.books)
        }
    }
    StepColumn(actions = {}) {
        Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
            Sweep(running = state.running)
        }
        Title(stringResource(R.string.onb_scanning_title))
        val books = pluralStringResource(R.plurals.onb_books, state.books, state.books.toString())
        val folders = pluralStringResource(R.plurals.onb_folders, state.folders, state.folders.toString())
        val lang = LocalContext.current.resources.configuration.locales[0]?.language ?: "en"
        AkText(
            LibraryLogic.digits("$books · $folders", lang),
            AkTheme.type.title3,
            Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = AkTheme.colors.t2,
        )
    }
}

/** The scan sweep: an arc that turns while the scan runs; still with Remove animations. */
@Composable
private fun Sweep(running: Boolean) {
    val c = AkTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val turn = if (running && !reduceMotion) {
        val t = rememberInfiniteTransition(label = "sweep")
        t.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "turn").value
    } else {
        0f
    }
    Canvas(Modifier.size(160.dp)) {
        val stroke = 10.dp.toPx()
        drawCircle(c.fill2, radius = size.minDimension / 2 - stroke, style = Stroke(stroke))
        drawArc(
            brush = Brush.sweepGradient(listOf(Color.Transparent, c.accent), center = Offset(size.width / 2, size.height / 2)),
            startAngle = turn,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = Offset(stroke, stroke),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * stroke, size.height - 2 * stroke),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

// --- O05 ---------------------------------------------------------------------

@Composable
private fun Ready(language: String, onDone: (books: Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by produceState<ScanState?>(null) { Scans.observe(context).collect { value = it } }
    val s = state ?: return
    StepColumn(
        actions = {
            AkButton(stringResource(R.string.onb_open_library), {
                scope.launch {
                    Settings(context).setOnboardingDone(true)
                    onDone(s.books)
                }
            }, Modifier.fillMaxWidth())
        },
    ) {
        Mark()
        Title(stringResource(R.string.onb_ready_title))
        val books = pluralStringResource(R.plurals.onb_books, s.books, s.books.toString())
        val folders = pluralStringResource(R.plurals.onb_folders, s.folders, s.folders.toString())
        AkText(
            LibraryLogic.digits(stringResource(R.string.onb_ready_summary, books, folders), language),
            AkTheme.type.title3,
            Modifier.padding(top = 12.dp),
            color = AkTheme.colors.t2,
        )
        Spacer(Modifier.height(24.dp))
        Column(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), floating = false),
        ) {
            s.topFolders.forEach { (name, count) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        val short = name.substringAfterLast('/')
                        AkText(short, AkTheme.type.body.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                        // The path only where it says more than the name.
                        if (short != name) AkText(name, AkTheme.type.footnote, color = AkTheme.colors.t2, maxLines = 1)
                    }
                    AkText(
                        LibraryLogic.digits(pluralStringResource(R.plurals.onb_books, count, count.toString()), language),
                        AkTheme.type.subhead,
                        color = AkTheme.colors.t2,
                    )
                }
            }
        }
        val more = s.folders - s.topFolders.size
        if (more > 0) {
            AkText(
                LibraryLogic.digits(pluralStringResource(R.plurals.onb_more_folders, more, more.toString()), language),
                AkTheme.type.subhead,
                Modifier.padding(top = 12.dp, start = 16.dp),
                color = AkTheme.colors.t2,
            )
        }
    }
}
