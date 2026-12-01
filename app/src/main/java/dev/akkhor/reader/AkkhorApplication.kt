package dev.akkhor.reader

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.scan.Scans
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.engine.Engine
import dev.akkhor.reader.engine.EngineUnavailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** The process: starts the engine once, off the main thread. */
class AkkhorApplication : Application() {
    override fun attachBaseContext(base: Context) {
        // Before Android 13 the chosen language reaches the whole process,
        // not only the activity: workers, notifications, numbers, dates.
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    /** Work that outlives a screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The engine, started in the background at launch. */
    lateinit var engine: Deferred<EngineStatus>
        private set

    /** Room opened and the settings read; the splash stays until then (O01). */
    lateinit var startup: Deferred<AppSettings>
        private set

    override fun onCreate() {
        super.onCreate()
        AppLanguage.migrate(this)
        // Begun here, before any screen or worker runs; every engine call
        // waits for this one start (fonts registered, cache folder set).
        val begun = SystemClock.elapsedRealtime()
        Engine.begin(cacheDir.resolve("akkhor"))
        startup = scope.async(Dispatchers.IO) {
            val settings = runCatching {
                // Opens akkhor.db now, so the Library's first frame has its rows.
                AkkhorDatabase.get(this@AkkhorApplication).openHelper.writableDatabase
                Settings(this@AkkhorApplication).current()
            }.getOrDefault(AppSettings())
            Log.i(TIMING, "room and settings ${SystemClock.elapsedRealtime() - begun} ms")
            // Keeps the library fresh: unchanged files are skipped, so this is quick.
            if (settings.onboardingDone) Scans.start(this@AkkhorApplication)
            settings
        }
        engine = scope.async {
            try {
                Engine.awaitStarted()
                // Measured against the cold-start target (A1 review #14); the
                // smoke test prints these lines.
                Log.i(TIMING, "engine start ${SystemClock.elapsedRealtime() - begun} ms")
                EngineStatus.Ready(Engine.version())
            } catch (e: EngineUnavailable) {
                EngineStatus.Unavailable(e.message ?: "unavailable")
            }
        }
    }
}

/** Whether the engine library loaded and matches the app's interface version. */
sealed interface EngineStatus {
    data class Ready(val version: String) : EngineStatus

    data class Unavailable(val reason: String) : EngineStatus
}

/** Log tag of start-up timings. */
internal const val TIMING = "AkkhorTiming"
