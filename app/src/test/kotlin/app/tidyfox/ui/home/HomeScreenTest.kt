package app.tidyfox.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val state = HomeUiState(
        totals = listOf(KindTotal(FileKind.PDF, 2, 300), KindTotal(FileKind.OTHER, 1, 50)),
        largest = listOf(docFile(1, 200, name = "DBMS notes.pdf")),
        lastScan = FileScanResult(FileAccess.ALL_FILES, 3, 3, 0, 0, Instant.EPOCH, Duration.ofMillis(1234)),
        loading = false,
    )

    private var picked = 0
    private var trash = 0

    private fun show(s: HomeUiState = state, readOnly: Boolean = false) = compose.setContent {
        HomeScreen(s, readOnly, {}, {}, onPickFilesClick = { picked++ }, onTrashClick = { trash++ })
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun showsTotalsByKindAndEveryKindRow() {
        show()

        compose.onNodeWithText("3 files · 350 B").assertIsDisplayed()
        listOf("PDFs", "Slides", "Documents", "Other files").forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onNodeWithText("Last scan: 3 files in 1.2 s").assertIsDisplayed()
    }

    @Test
    fun largestFilesSayModifiedNeverOpened() {
        show()

        scrollTo("DBMS notes.pdf")
        compose.onNodeWithText("DBMS notes.pdf").assertIsDisplayed()
        compose.onNodeWithText("Documents · modified Nov 2024").assertIsDisplayed()
    }

    @Test
    fun pickFilesAndTrashOpenTheirScreens() {
        show()

        scrollTo("Pick files")
        compose.onNodeWithText("Pick files").performClick()
        compose.onNodeWithContentDescription("Trash and archive").performClick()

        assertThat(picked).isEqualTo(1)
        assertThat(trash).isEqualTo(1)
    }

    @Test
    fun pickedFoldersAreReadOnlyAndOfferNoCleanup() {
        show(readOnly = true)

        compose.onNodeWithText("Picked folders are read-only").assertIsDisplayed()
        compose.onNodeWithText("Pick files").assertDoesNotExist()
    }
}
