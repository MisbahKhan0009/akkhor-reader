package dev.akkhor.reader.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * One shared start for the whole process. [begin] starts the work once;
 * later calls get the same [Deferred]. [await] waits for that start, and
 * also waits when [begin] has not been called yet, so a caller that runs
 * before the Application (a content provider) cannot race it. A failed
 * start fails every [await] with the same error.
 */
internal class StartGate(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val begun = CompletableDeferred<Deferred<Unit>>()
    private var started: Deferred<Unit>? = null

    /** Starts [work] the first time; later calls return the first start. */
    fun begin(work: suspend () -> Unit): Deferred<Unit> = synchronized(this) {
        started ?: scope.async { work() }.also {
            started = it
            begun.complete(it)
        }
    }

    /** Waits until the start is done; throws what the start threw. */
    suspend fun await() {
        begun.await().await()
    }

    /** True once a start finished without an error. */
    val isReady: Boolean
        get() = synchronized(this) { started }?.let { it.isCompleted && !it.isCancelled } ?: false
}

/**
 * Gets something that must be released (a book handle, an export, a
 * search) without leaking it when the caller is cancelled. [acquire] runs
 * to the end on [dispatcher] even if the caller is cancelled meanwhile.
 * `withContext` drops its result when the caller was cancelled by the
 * time it resumes (prompt cancellation), so the value is kept aside
 * inside the block: if the caller never gets it, [release] runs and the
 * cancellation is thrown. An [acquire] that throws has nothing to release.
 */
internal suspend fun <T> acquireSafely(
    dispatcher: CoroutineDispatcher,
    acquire: () -> T,
    release: suspend (T) -> Unit,
): T {
    val held = AtomicReference<Holder<T>?>(null)
    try {
        return withContext(dispatcher + NonCancellable) {
            jsonGuard(acquire).also { held.set(Holder(it)) }
        }
    } catch (e: CancellationException) {
        held.getAndSet(null)?.let { withContext(NonCancellable) { release(it.value) } }
        throw e
    }
}

private class Holder<T>(val value: T)

/** Opens with [open], runs [block], and always closes, also when cancelled. */
internal suspend fun <B, R> using(open: suspend () -> B, close: suspend (B) -> Unit, block: suspend (B) -> R): R {
    val opened = open()
    try {
        return block(opened)
    } finally {
        withContext(NonCancellable) { close(opened) }
    }
}

/**
 * Runs [block]; if the caller is cancelled while it runs, [onCancel] runs
 * at once (not after the block), so a native call that is already
 * running can be told to stop.
 */
internal suspend fun <T> stopOnCancel(onCancel: () -> Unit, block: suspend () -> T): T = coroutineScope {
    val finished = AtomicBoolean(false)
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            if (!finished.get()) onCancel()
        }
    }
    try {
        block()
    } finally {
        finished.set(true)
        watcher.cancel()
    }
}

/** A JSON answer of a shape the app does not expect becomes [EngineError.Internal]. */
internal inline fun <T> jsonGuard(block: () -> T): T = try {
    block()
} catch (e: JSONException) {
    throw EngineError.Internal("The engine's answer could not be read: ${e.message}")
}
