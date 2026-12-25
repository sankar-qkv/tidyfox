package app.tidyfox.ui.command

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.CommandType
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.analyzers.command.Refusal
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.index.CommandMatches
import app.tidyfox.index.FoundFile
import app.tidyfox.index.WhyFound
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h1600dp")
class CommandScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var corrected: Command? = null
    private var submitted: String? = null
    private var reviews = 0

    private fun show(text: String, state: CommandUiState) = compose.setContent {
        CommandScreen(text, state, SnackbarHostState(), {}, { submitted = it }, { corrected = it }, {}, {}, {}, {}, {}, { reviews++ }, {})
    }

    @Test
    fun showsWhatWasUnderstoodAndLetsAPartBeDropped() {
        val command = Command(CommandAction.TRASH, topic = "dbms", types = setOf(CommandType.PDF), dates = DateSpan(until = LocalDate.of(2025, 1, 1)))
        val file = FoundFile(IndexedDoc(docFile(1, name = "dbms.pdf"), null), WhyFound.Name)
        show("trash", CommandUiState(command, dates = command.dates, matches = CommandMatches(listOf(file)), ticked = setOf(1)))

        compose.onNodeWithText("Move to trash").assertIsDisplayed()
        compose.onNodeWithText("Not modified since", substring = true).assertIsDisplayed()
        compose.onNodeWithText("In its name or title").assertIsDisplayed()
        compose.onNodeWithTag("review").assertIsEnabled().performClick()
        assertThat(reviews).isEqualTo(1)
        compose.onNodeWithText("About “dbms”").performClick()
        assertThat(corrected).isEqualTo(command.copy(topic = null))
    }

    @Test
    fun similarFilesAreKeptApartFromTheOnesFound() {
        val found = FoundFile(IndexedDoc(docFile(1), null), WhyFound.InText(4))
        val similar = FoundFile(IndexedDoc(docFile(2), null), WhyFound.Similar)
        show("dbms", CommandUiState(Command(CommandAction.FIND, topic = "dbms"), matches = CommandMatches(listOf(found), listOf(similar))))

        compose.onNodeWithText("1 file found").assertIsDisplayed()
        compose.onNodeWithText("Similar files").assertIsDisplayed()
        compose.onNodeWithTag("review").assertDoesNotExist()
    }

    @Test
    fun askingForTheLargestShowsSizes() {
        val video = FoundFile(IndexedDoc(docFile(1, 2_000_000, name = "clip.mp4"), null), WhyFound.Filters)
        show("largest videos", CommandUiState(Command(CommandAction.FIND, largestFirst = true), matches = CommandMatches(listOf(video))))

        compose.onNodeWithText("MP4, 2.0 MB").assertIsDisplayed()
    }

    @Test
    fun aRefusalSaysWhyAndOffersExamples() {
        show("delete everything", CommandUiState(refusal = Refusal.TOO_BROAD))

        compose.onNodeWithText("That would be every document.", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("review").assertDoesNotExist()
        compose.onNodeWithText("Trash PDFs over 50 MB").performClick()
        assertThat(submitted).isEqualTo("Trash PDFs over 50 MB")
    }

    @Test
    fun theCourseStartNeedsAYearAndAMonth() {
        var chosen: YearMonth? = null
        compose.setContent { StudyStartDialog({ chosen = it }, {}, thisYear = 2026) }

        compose.onNodeWithText("Done").performClick()
        assertThat(chosen).isNull()
        compose.onNodeWithText("2024").performClick()
        compose.onNodeWithText("Jul").performClick()
        compose.onNodeWithText("Done").performClick()
        assertThat(chosen).isEqualTo(YearMonth.of(2024, 7))
    }
}
