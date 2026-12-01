package dev.akkhor.reader

import android.app.Application
import android.content.Context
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

    override fun onCreate() {
        super.onCreate()
        AppLanguage.migrate(this)
        // Begun here, before any screen or worker runs; every engine call
        // waits for this one start (fonts registered, cache folder set).
        Engine.begin(cacheDir.resolve("akkhor"))
        engine = scope.async {
            try {
                Engine.awaitStarted()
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
