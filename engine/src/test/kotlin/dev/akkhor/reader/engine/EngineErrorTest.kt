package dev.akkhor.reader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineErrorTest {
    @Test
    fun everyKindHasItsOwnType() {
        val expected = mapOf(
            1 to EngineError.Damaged::class,
            2 to EngineError.Protected::class,
            3 to EngineError.PasswordNeeded::class,
            4 to EngineError.WrongPassword::class,
            5 to EngineError.Unsupported::class,
            6 to EngineError.NotFound::class,
            7 to EngineError.OutOfRange::class,
            8 to EngineError.Cancelled::class,
            9 to EngineError.UnknownFormat::class,
            10 to EngineError.Io::class,
            11 to EngineError.InvalidArgument::class,
            12 to EngineError.Internal::class,
        )
        for ((kind, type) in expected) {
            val e = EngineError.of(kind, "message $kind", "openPath")
            assertEquals(type, e::class)
            assertEquals(kind, e.kind)
            assertEquals("message $kind", e.message)
        }
    }

    @Test
    fun unknownKindsKeepTheirNumber() {
        val e = EngineError.of(42, "new kind", "info")
        assertTrue(e is EngineError.Other)
        assertEquals(42, e.kind)
        val none = EngineError.of(0, null, "info")
        assertTrue(none is EngineError.Other)
        assertEquals(0, none.kind)
    }

    @Test
    fun missingMessageNamesTheCall() {
        assertEquals("openFd failed", EngineError.of(10, null, "openFd").message)
        assertEquals("openFd failed", EngineError.of(10, "  ", "openFd").message)
    }

    @Test
    fun passwordKindsMatchTheApiDoc() {
        assertTrue(EngineError.of(3, "x", "openPath") is EngineError.PasswordNeeded)
        assertTrue(EngineError.of(4, "x", "openPath") is EngineError.WrongPassword)
    }
}
