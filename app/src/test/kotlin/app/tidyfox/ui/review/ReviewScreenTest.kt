package app.tidyfox.ui.review

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h850dp")
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val happened = mutableListOf<String>()

    private fun show(state: ReviewUiState) = compose.setContent {
        ReviewScreen(
            state, { happened += "back" }, { happened += "done" }, { happened += "toggle $it" }, {}, {},
            { happened += "confirm" }, {}, {}, { happened += "undo" },
        )
    }

    private fun reviewing(ticked: Set<Long>) = ReviewUiState.Reviewing(
        items = listOf(docFile(1, name = "Optics.pdf"), docFile(2, name = "Waves.pdf")),
        reasons = mapOf(1L to ActionReason.ASKED_FOR, 2L to ActionReason.ASKED_FOR),
        ticked = ticked, operation = ReviewOperation.ARCHIVE, zipName = "Physics", zipFolder = "Archive",
    )

    @Test
    fun theTitleCountsOnlyTickedFiles() {
        show(reviewing(setOf(1)))

        compose.onNodeWithText("1 file to archive").assertIsDisplayed()
        compose.onNodeWithText("Waves.pdf").performClick()
        compose.onNodeWithTag("confirm").performClick()
        assertThat(happened).containsExactly("toggle 2", "confirm").inOrder()
    }

    @Test
    fun nothingTickedCannotBeConfirmed() {
        show(reviewing(emptySet()))
        compose.onNodeWithTag("confirm").assertIsNotEnabled()
    }

    @Test
    fun aFinishedBatchCanBeUndoneOrLeft() {
        show(ReviewUiState.Done(FileBatchResult("b", ActionType.ARCHIVE, succeeded = 5, failed = 0, bytes = 10)))

        compose.onNodeWithText("Undo").performClick()
        compose.onNodeWithText("Done").performClick()
        assertThat(happened).containsExactly("undo", "done").inOrder()
    }

    @Test
    fun nothingToUndoWhenNothingMoved() {
        show(ReviewUiState.Done(FileBatchResult("b", ActionType.TRASH, succeeded = 0, failed = 2, bytes = 0)))
        compose.onNodeWithText("Undo").assertDoesNotExist()
    }
}
