package app.tidyfox.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h850dp")
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val state = HomeUiState(
        totals = listOf(KindTotal(FileKind.PDF, 2, 300), KindTotal(FileKind.OTHER, 1, 50)),
        largest = listOf(docFile(1, 200, name = "DBMS notes.pdf")),
        lastScan = FileScanResult(FileAccess.ALL_FILES, 3, 3, 0, 0, Instant.EPOCH, Duration.ofMillis(1234)),
        loading = false,
    )

    private val asked = mutableListOf<String>()
    private val opened = mutableListOf<String>()

    private fun showHome(s: HomeUiState = state, readOnly: Boolean = false) = compose.setContent {
        HomeScreen(
            s, readOnly, { opened += "access" }, { opened += "folder" }, { asked += it },
            { opened += "storage" }, { opened += "browse" }, { opened += "new" }, { opened += "due" },
        )
    }

    @Test
    fun sendsWhatIsTypedAndIgnoresAnEmptyBox() {
        showHome()

        compose.onNodeWithText("What should we tidy?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Show files").performClick()
        compose.onNodeWithTag("command").performTextInput("find my slides")
        compose.onNodeWithContentDescription("Show files").performClick()

        assertThat(asked).containsExactly("find my slides")
    }

    @Test
    fun theEmptyBoxInvitesOwnWordsThenShowsExamples() {
        compose.mainClock.autoAdvance = false
        showHome()
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithText("Ask in your own words", useUnmergedTree = true).assertExists()

        compose.mainClock.advanceTimeBy(4_200)
        compose.onNodeWithText("Try “my physics notes from May”", useUnmergedTree = true).assertExists()
    }

    @Test
    fun examplesStorageAndBrowseAreOneTapAway() {
        showHome()

        compose.onNodeWithText("Find slides from last month").performClick()
        compose.onNodeWithText("3 files, 350 B").performClick()
        compose.onNodeWithContentDescription("Browse everything").performClick()

        assertThat(asked).containsExactly("Find slides from last month")
        assertThat(opened).containsExactly("storage", "browse").inOrder()
    }

    @Test
    fun filesWaitingForAnAnswerAreMentionedOnlyWhenThereAreSome() {
        showHome(state.copy(downloads = HomeDownloads(newCount = 2, dueCount = 1, datedCount = 1)))

        compose.onNodeWithText("2 new files", substring = true).performClick()
        compose.onNodeWithText("reached its date", substring = true).performClick()
        assertThat(opened).containsExactly("new", "due").inOrder()
    }

    @Test
    fun theFirstScanHasNothingToAskForYet() {
        showHome(HomeUiState(isScanning = true, loading = false))

        compose.onNodeWithText("Looking through your files…").assertIsDisplayed()
        compose.onNodeWithTag("command").assertDoesNotExist()
    }

    @Test
    fun pickedFoldersAreReadOnlyAndOfferNoCleanup() {
        showHome(readOnly = true)
        compose.onNodeWithText("Picked folders are read-only").assertIsDisplayed()
    }

    @Test
    fun browseLeavesOutEmptyPlacesAndCleanupOfReadOnlyFolders() {
        val places = mutableListOf<Place>()
        compose.setContent { BrowseScreen(state.copy(groups = HomeGroups(subjectCount = 4)), readOnly = true, {}, { places += it }) }

        compose.onNodeWithText("Copies").assertDoesNotExist()
        compose.onNodeWithText("Pick files yourself").assertDoesNotExist()
        compose.onNodeWithText("4", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Topics").performClick()
        compose.onNodeWithText("Trash and archive").performClick()
        compose.onNodeWithText("Settings").performScrollTo().performClick()
        assertThat(places).containsExactly(Place.SUBJECTS, Place.TRASH, Place.SETTINGS).inOrder()
    }

    @Test
    fun storageShowsOnlyKindsThePhoneHasAndLeadsToTheLargest() {
        compose.setContent { StorageScreen(state, {}, { opened += "largest" }) }

        compose.onNodeWithText("350 B on this phone").assertIsDisplayed()
        compose.onNodeWithText("PDFs", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Slides", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Last scan: 3 files in 1.2 s").assertIsDisplayed()
        compose.onNodeWithText("See the largest files").performClick()
        assertThat(opened).containsExactly("largest")
    }

    @Test
    fun everyKindGetsAtLeastOneSheet() {
        assertThat(sheetsFor(1, 1_000_000)).isEqualTo(1)
        assertThat(sheetsFor(500, 1_000)).isEqualTo(18)
        assertThat(sheetsFor(0, 0)).isEqualTo(1)
    }

    @Test
    fun largestFilesSayModifiedNeverOpened() {
        compose.setContent { LargestScreen(state.largest, {}, {}) }

        compose.onNodeWithText("DBMS notes.pdf").assertIsDisplayed()
        compose.onNodeWithText("Modified Nov 2024").assertIsDisplayed()
    }
}
