package dev.akkhor.reader.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The wrapper covers the whole engine interface: every `external fun` in
 * the copied Native.kt is called from the wrapper's sources. A new engine
 * commit with a new call fails here until the wrapper has it.
 */
class WrapperCoverageTest {
    // Unit tests run in the module folder.
    private val native = File("src/main/java/dev/akkhor/Native.kt")
    private val wrapper = File("src/main/kotlin/dev/akkhor/reader/engine")

    @Test
    fun everyNativeCallIsWrapped() {
        assertTrue("Native.kt not found from ${File(".").absolutePath}", native.isFile)
        val declared = Regex("""external fun (\w+)""").findAll(native.readText()).map { it.groupValues[1] }.toSet()
        val used = wrapper.walk().filter { it.extension == "kt" }
            .flatMap { f -> Regex("""Native\.(\w+)\(""").findAll(f.readText()).map { it.groupValues[1] } }
            .toSet()
        assertEquals("calls in Native.kt the wrapper does not use", emptySet<String>(), declared - used)
        assertEquals("calls the wrapper uses that Native.kt lacks", emptySet<String>(), used - declared)
    }

    @Test
    fun theInterfaceIsVersionTwo() {
        assertTrue(native.readText().contains("const val API_VERSION = 2"))
    }
}
