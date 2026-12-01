package dev.akkhor.reader.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The start gate, cancellation-safe acquire, the always-close helper,
 * the render cancel hook and the JSON guard. These run on the JVM with
 * fakes in place of the native calls.
 */
class LifecycleTest {
    private fun gate() = StartGate(CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Test
    fun callersWaitForTheOneStart() = runBlocking {
        val gate = gate()
        val release = CompletableDeferred<Unit>()
        val order = Collections.synchronizedList(mutableListOf<String>())
        val runs = AtomicInteger()
        // A caller that comes before the start was even begun waits too.
        val early = async(Dispatchers.IO) {
            gate.await()
            order += "early"
        }
        gate.begin {
            runs.incrementAndGet()
            release.await()
            order += "start"
        }
        val late = async(Dispatchers.IO) {
            gate.await()
            order += "late"
        }
        delay(100)
        assertTrue("nobody runs before the start ends", order.isEmpty())
        assertFalse(gate.isReady)
        release.complete(Unit)
        withTimeout(5_000) {
            early.await()
            late.await()
        }
        assertEquals("start", order.first())
        assertEquals(3, order.size)
        assertTrue(gate.isReady)
        // A second begin is the same start; its work never runs.
        gate.begin { runs.incrementAndGet() }.await()
        assertEquals(1, runs.get())
    }

    @Test
    fun aFailedStartFailsEveryCaller() = runBlocking {
        val gate = gate()
        gate.begin { throw EngineUnavailable("no library") }
        repeat(2) {
            try {
                gate.await()
                fail("await should throw")
            } catch (e: EngineUnavailable) {
                assertEquals("no library", e.message)
            }
        }
        assertFalse(gate.isReady)
    }

    @Test
    fun aCancelledWaiterDoesNotCancelTheStart() = runBlocking {
        val gate = gate()
        val release = CompletableDeferred<Unit>()
        val started = gate.begin { release.await() }
        val waiter = launch(Dispatchers.IO) { gate.await() }
        delay(50)
        waiter.cancelAndJoin()
        release.complete(Unit)
        withTimeout(5_000) { started.await() }
        assertTrue(gate.isReady)
    }

    @Test
    fun acquireReleasesWhenTheCallerIsCancelledMidway() = runBlocking {
        val inside = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val released = Collections.synchronizedList(mutableListOf<Int>())
        val job = launch(Dispatchers.Default) {
            acquireSafely(Dispatchers.IO, {
                inside.countDown()
                proceed.await(5, TimeUnit.SECONDS)
                42
            }, { released += it })
            fail("a cancelled caller must not get the value")
        }
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        job.cancel()
        proceed.countDown()
        job.join()
        assertEquals(listOf(42), released)
    }

    @Test
    fun acquireKeepsTheValueWhenNotCancelled() = runBlocking {
        val released = mutableListOf<Int>()
        val v = acquireSafely(Dispatchers.IO, { 7 }, { released += it })
        assertEquals(7, v)
        assertTrue(released.isEmpty())
    }

    @Test
    fun acquireThatFailsHasNothingToRelease() = runBlocking {
        val released = mutableListOf<Int>()
        try {
            acquireSafely<Int>(Dispatchers.IO, { throw EngineError.NotFound("gone") }, { released += it })
            fail("should throw")
        } catch (e: EngineError.NotFound) {
            assertEquals("gone", e.message)
        }
        assertTrue(released.isEmpty())
    }

    @Test
    fun usingClosesOnSuccessFailureAndCancel() = runBlocking {
        val closed = Collections.synchronizedList(mutableListOf<String>())
        assertEquals(3, using({ "a" }, { closed += it }, { it.length + 2 }))
        try {
            using({ "b" }, { closed += it }, { throw IllegalStateException("boom") })
        } catch (e: IllegalStateException) {
            assertEquals("boom", e.message)
        }
        val inBlock = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) {
            using({ "c" }, { closed += it }, {
                inBlock.complete(Unit)
                delay(10_000)
            })
        }
        inBlock.await()
        job.cancelAndJoin()
        assertEquals(listOf("a", "b", "c"), closed)
    }

    @Test
    fun cancellingARunningCallStopsItAtOnce() = runBlocking {
        val inside = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        val stops = AtomicInteger()
        val job = launch(Dispatchers.Default) {
            stopOnCancel({
                stops.incrementAndGet()
                stopped.countDown()
            }) {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    inside.countDown()
                    // Stands in for a native render that only ends when told to.
                    assertTrue("the stop came while the call ran", stopped.await(5, TimeUnit.SECONDS))
                }
            }
        }
        assertTrue(inside.await(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertEquals(1, stops.get())
    }

    @Test
    fun aCallThatEndsNormallyIsNotStopped() = runBlocking {
        val stops = AtomicInteger()
        assertEquals(5, stopOnCancel({ stops.incrementAndGet() }) { 5 })
        try {
            stopOnCancel({ stops.incrementAndGet() }) { throw EngineError.Io("disk") }
        } catch (e: EngineError.Io) {
            assertEquals("disk", e.message)
        }
        assertEquals(0, stops.get())
    }

    @Test
    fun oddJsonBecomesAnInternalEngineError() {
        try {
            jsonGuard { EngineJson.range("{}") }
            fail("should throw")
        } catch (e: EngineError) {
            assertSame(EngineError.Internal::class.java, e::class.java)
            assertEquals(EngineError.INTERNAL, e.kind)
        }
        try {
            jsonGuard { EngineJson.outline("not json") }
            fail("should throw")
        } catch (e: EngineError.Internal) {
            assertTrue(e.message!!.startsWith("The engine's answer could not be read"))
        }
    }

    @Test
    fun cancellationIsNotSwallowedByTheJsonGuard() {
        try {
            jsonGuard { throw CancellationException("stop") }
            fail("should throw")
        } catch (e: CancellationException) {
            assertEquals("stop", e.message)
        }
    }
}
