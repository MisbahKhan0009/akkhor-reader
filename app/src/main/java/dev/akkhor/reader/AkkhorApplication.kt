package dev.akkhor.reader

import android.app.Application
import dev.akkhor.reader.engine.Engine
import dev.akkhor.reader.engine.EngineUnavailable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** The process: starts the engine once, off the main thread. */
class AkkhorApplication : Application() {
    /** Work that outlives a screen. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The engine, started in the background at launch. */
    lateinit var engine: Deferred<EngineStatus>
        private set

    override fun onCreate() {
        super.onCreate()
        engine = scope.async {
            try {
                Engine.start(cacheDir.resolve("akkhor"))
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
