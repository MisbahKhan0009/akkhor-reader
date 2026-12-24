package dev.akkhor.reader.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.db.ShelfCount
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.scan.ScanState
import dev.akkhor.reader.data.settings.AppSettings
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.design.AkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun theHeroSaysThePageTheBookWasLeftOn() {
        var opened = 0
        var shown by mutableStateOf(book("epub", BookStatus.READING, 0.04).copy(coverFile = "", page = 9, pageTotal = 214))
        show { HeroCard(shown, words, "en") { opened++ } }
        compose.onNodeWithContentDescription("Continue reading, Linear Algebra, Page 9 of 214").performClick()
        assertEquals(1, opened)
        // Not counted yet: what the card says.
        compose.runOnIdle { shown = shown.copy(page = null, pageTotal = null) }
        compose.onNodeWithContentDescription("Continue reading, Linear Algebra, 4%").assertExists()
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

    private fun show(content: @Composable BoxScope.() -> Unit) = compose.setContent {
        AkTheme(dark = true, glassBlur = false, reduceMotion = true) { Box(Modifier.fillMaxSize(), content = content) }
    }

    private fun shelf(id: Long, name: String, auto: String? = null, count: Int = 0, enabled: Boolean = true) =
        ShelfCount(id, name, id.toInt(), auto, enabled, count)

    @Test
    fun aCardWhileChoosingSaysWhetherItIsChosen() {
        show { BookCard(book("epub", BookStatus.NEW, 0.0), words, "en", chosen = true, onOpen = {}) }
        compose.onNodeWithContentDescription("Linear Algebra, Gilbert Strang, New").assertIsOn()
    }

    @Test
    fun theSelectionBarNamesItsActions() {
        var shared = 0
        show { SelectionBar(3, "en", onShare = { shared++ }, onShelf = {}, onFinished = {}, onRemove = {}) }
        compose.onNodeWithText("3 selected").assertExists()
        compose.onNodeWithContentDescription("Add 3 books to a shelf").assertIsEnabled()
        compose.onNodeWithContentDescription("Share 3 books").performClick()
        assertEquals(1, shared)
    }

    @Test
    fun withNothingChosenTheActionsRest() {
        show { SelectionBar(0, "en", onShare = {}, onShelf = {}, onFinished = {}, onRemove = {}) }
        compose.onNodeWithContentDescription("Remove 0 books from library").assertIsNotEnabled()
    }

    @Test
    fun aMixedShelfStaysUntouchedAndANewOneIsAdded() {
        var change: ShelfChange? = null
        show {
            AddToShelfSheet(
                chosen = setOf(1, 2),
                shelves = listOf(shelf(10, "Tagore"), shelf(11, "University"), shelf(12, "PDF", auto = "format:pdf")),
                booksOf = mapOf(10L to setOf(1L)),
                fans = emptyMap(),
                language = "en",
                origin = TransformOrigin.Center,
                onClose = {},
            ) { change = it }
        }
        compose.onNodeWithText("Add 2 books to shelves").assertExists()
        compose.onNodeWithText("1 of 2 already here").assertExists()
        // An automatic shelf takes no books by hand.
        compose.onNodeWithText("PDF").assertDoesNotExist()
        compose.onNodeWithText("University").performClick()
        compose.onNodeWithText("All 2 will be added").assertExists()
        // The name still in the field counts.
        compose.onNodeWithContentDescription("New shelf").performTextInput("Poetry")
        compose.onNodeWithContentDescription("Done").performClick()
        compose.waitForIdle()
        assertEquals(listOf(11L), change?.add)
        assertEquals(emptyList<Long>(), change?.remove)
        assertEquals(listOf("Poetry"), change?.create)
    }

    @Test
    fun shelvesMoveAndSwitchForTalkBack() {
        var order: List<Long>? = null
        var switched: Pair<Long, Boolean>? = null
        val actions = ShelfActions({ _, _ -> }, {}, {}, { order = it }, { s, on -> switched = s.id to on })
        show {
            ShelvesPage(
                listOf(shelf(3, "x", auto = "unfinished", count = 13), shelf(4, "x", auto = "format:pdf", enabled = false), shelf(1, "University", count = 25), shelf(2, "Tagore", count = 3)),
                emptyMap(), "en", actions,
            ) {}
        }
        compose.onNodeWithText("25 books", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Reading").assertIsOn()
        compose.onNodeWithText("PDF").performScrollTo().assertIsOff().performClick()
        assertEquals(4L to true, switched)
        val handle = compose.onNodeWithContentDescription("Reorder University, drag up or down")
        val down = handle.fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == "Move down" }
        compose.runOnIdle { down.action() }
        assertEquals(listOf(2L, 1L), order)
    }

    @Test
    fun aDraggedShelfTakesAnotherPlace() {
        var order: List<Long>? = null
        val actions = ShelfActions({ _, _ -> }, {}, {}, { order = it }, { _, _ -> })
        show { ShelvesPage(listOf(shelf(1, "A"), shelf(2, "B"), shelf(3, "C")), emptyMap(), "en", actions) {} }
        compose.onNodeWithContentDescription("Reorder A, drag up or down").performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(0f, 20.dp.toPx())) }
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(2L, 3L, 1L), order)
    }

    @Test
    fun aShelfIsRenamedInline() {
        var renamed: Pair<Long, String>? = null
        val actions = ShelfActions({ id, name -> renamed = id to name }, {}, {}, {}, { _, _ -> })
        show { ShelvesPage(listOf(shelf(1, "Tagore")), emptyMap(), "en", actions) {} }
        compose.onNodeWithText("Tagore").performClick()
        compose.onNodeWithContentDescription("Shelf name").performTextReplacement("Rabindranath")
        compose.onNodeWithContentDescription("Shelf name").performImeAction()
        compose.waitForIdle()
        assertEquals(1L to "Rabindranath", renamed)
    }

    @Test
    fun deleteRestsWhileItRunsAndAfterAChangedFile() {
        var busy by mutableStateOf(true)
        var result by mutableStateOf<DeleteResult?>(null)
        show { DeleteConfirm(book("pdf", BookStatus.NEW, 0.0), busy, result, onCancel = {}, onDelete = {}) }
        compose.onNodeWithText("Deleting").assertIsNotEnabled()
        compose.runOnIdle {
            busy = false
            result = DeleteResult.CHANGED
        }
        compose.onNodeWithText("Delete").assertIsNotEnabled()
        compose.onNodeWithText("Cancel").assertIsEnabled()
        compose.runOnIdle { result = DeleteResult.FAILED }
        compose.onNodeWithText("Delete").assertIsEnabled()
    }

    @Test
    fun theMenuKeepsBesideItsCard() {
        var origin = TransformOrigin.Center
        val place = BesideCard(gap = 8, margin = 16, top = 40) { origin = it }
        val screen = IntSize(390, 844)
        val menu = IntSize(250, 330)
        fun at(card: IntRect) = place.calculatePosition(card, screen, LayoutDirection.Ltr, menu)
        // Room above: over the card, from its top left corner.
        assertEquals(IntOffset(20, 62), at(IntRect(20, 400, 187, 650)))
        assertEquals(TransformOrigin(0f, 1f), origin)
        // Right column, near the top: under the card, from its right corner.
        assertEquals(IntOffset(108, 358), at(IntRect(203, 100, 358, 350)))
        assertEquals(TransformOrigin(1f, 0f), origin)
        // A card taller than what is left stays on the screen.
        val y = at(IntRect(20, 200, 187, 700)).y
        assertTrue(y >= 40 && y + 330 <= 844 - 16)
    }

    @Test
    fun theAddButtonOffersAFileOrAFolder() {
        val picked = ArrayList<String>()
        show { AddBooksButton(BookPickers(openFile = { picked += "file" }, addFolder = { picked += "folder" })) }
        compose.onNodeWithContentDescription("Add books").performClick()
        compose.onNodeWithText("Open a file").performClick()
        compose.waitForIdle()
        // The menu closed with the choice.
        compose.onNodeWithText("Add a folder").assertDoesNotExist()
        compose.onNodeWithContentDescription("Add books").performClick()
        compose.onNodeWithText("Add a folder").performClick()
        compose.waitForIdle()
        assertEquals(listOf("file", "folder"), picked)
    }
}
