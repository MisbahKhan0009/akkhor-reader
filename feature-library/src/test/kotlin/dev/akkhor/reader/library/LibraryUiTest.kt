package dev.akkhor.reader.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.design.AkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Library states in Compose on the JVM (Robolectric): a card's one label (L01) and the empty library (L07). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val words = LibraryLogic.LabelWords(new = "New", finished = "Finished")

    private fun book(format: String, status: String, progress: Double) = BookEntity(
        id = 1, path = "/b/x.$format", name = "x.$format", folder = "Download", format = format,
        size = 1000, mtime = 1, title = "Linear Algebra", authors = "Gilbert Strang",
        status = status, progress = progress, addedAt = 0,
    )

    @Test
    fun aPdfCardSaysItsFormatAndProgress() {
        compose.setContent {
            AkTheme(dark = true, glassBlur = false, reduceMotion = true) {
                BookCard(book("pdf", BookStatus.READING, 0.48), words, "en", onOpen = {})
            }
        }
        compose.onNodeWithContentDescription("Linear Algebra, Gilbert Strang, PDF · 48%").assertExists()
    }

    @Test
    fun anEpubCardSaysNewAndBanglaDigitsShow() {
        compose.setContent {
            AkTheme(dark = false, glassBlur = false, reduceMotion = true) {
                BookCard(book("epub", BookStatus.READING, 0.12), words, "bn", onOpen = {})
            }
        }
        compose.onNodeWithContentDescription("Linear Algebra, Gilbert Strang, ১২%").assertExists()
    }

    @Test
    fun theEmptyLibrarySaysWhatWasSearched() {
        compose.setContent {
            AkTheme(dark = true, glassBlur = false, reduceMotion = true) {
                LibraryEmpty("Library", PaddingValues(), AppSettings(scope = ScanScope.DEVICE), ScanState(false, true, 0, 0)) {}
            }
        }
        compose.onNodeWithText("No books found").assertExists()
        compose.onNodeWithText("Searched the whole phone, except app data and hidden folders.").assertExists()
        compose.onNodeWithText("Books count when they are PDF, EPUB, MOBI, AZW3, FB2, CBZ or TXT files.").assertExists()
        compose.onNodeWithText("Scan again").assertExists()
        compose.onNodeWithText("Choose folders").assertExists()
        compose.onNodeWithText("Open a file").assertExists()
    }

    @Test
    fun theEmptyLibraryWaitsWhileAScanRuns() {
        compose.setContent {
            AkTheme(dark = true, glassBlur = false, reduceMotion = true) {
                LibraryEmpty("Library", PaddingValues(), AppSettings(scope = ScanScope.FOLDERS), ScanState(true, false, 0, 0)) {}
            }
        }
        compose.onNodeWithText("Looking for books").assertExists()
        compose.onNodeWithText("No books found").assertDoesNotExist()
    }
}
