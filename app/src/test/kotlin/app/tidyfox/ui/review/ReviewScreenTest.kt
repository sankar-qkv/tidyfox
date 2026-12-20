package app.tidyfox.ui.review

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.actions.ActionPlan
import app.tidyfox.actions.BatchResult
import app.tidyfox.actions.SafetyViolation
import app.tidyfox.ui.home.testFile
import app.tidyfox.ui.theme.TidyfoxTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val toggled = mutableListOf<Long>()
    private var confirms = 0
    private var undos = 0

    private val plan = ActionPlan.pickedByHand(listOf(testFile(1, 100, name = "IMG_beach.jpg"), testFile(2, 200)))

    private fun show(state: ReviewUiState) = compose.setContent {
        TidyfoxTheme(dynamicColor = false) {
            ReviewScreen(
                state = state,
                onBack = {},
                onToggle = { toggled += it },
                onConfirm = { confirms++ },
                onConfirmLargeBatch = {},
                onDismissLargeBatch = {},
                onUndo = { undos++ },
                onDone = {},
            )
        }
    }

    @Test
    fun everyFileShowsWhyItWasPicked() {
        show(ReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithText("2 of 2 files").assertIsDisplayed()
        assertThat(compose.onAllNodesWithText("Picked by you").fetchSemanticsNodes()).hasSize(2)
    }

    @Test
    fun tappingAFileUnticksIt() {
        show(ReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithContentDescription("IMG_beach.jpg").performClick()

        assertThat(toggled).containsExactly(1L)
    }

    @Test
    fun confirmMovesTicked() {
        show(ReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithText("Move to trash").performClick()

        assertThat(confirms).isEqualTo(1)
    }

    @Test
    fun nothingTickedMeansNothingToConfirm() {
        show(ReviewUiState.Reviewing(plan.items, emptySet()))

        compose.onNodeWithText("Move to trash").assertIsNotEnabled()
    }

    @Test
    fun aRefusalIsExplained() {
        show(ReviewUiState.Reviewing(plan.items, plan.ids, refusal = listOf(SafetyViolation.AlreadyTrashed(setOf(1)))))

        compose.onNodeWithText("Some of these files are already in the trash.").assertIsDisplayed()
    }

    @Test
    fun aHugeBatchAsksForASecondConfirmation() {
        show(ReviewUiState.Reviewing(plan.items, plan.ids, askSecondConfirmation = true))

        compose.onNodeWithText("Move them all").assertIsDisplayed()
    }

    @Test
    fun afterTrashingTheUserCanUndo() {
        show(ReviewUiState.Trashed(BatchResult("b", succeeded = 2, failed = 0, bytes = 300)))

        compose.onNodeWithText("Moved 2 files to trash").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()

        assertThat(undos).isEqualTo(1)
    }

    @Test
    fun filesAndroidDidNotMoveAreReported() {
        show(ReviewUiState.Trashed(BatchResult("b", succeeded = 1, failed = 1, bytes = 100)))

        compose.onNodeWithText("1 file could not be moved and is unchanged.").assertIsDisplayed()
    }

    @Test
    fun anExpiredReviewSaysNothingMoved() {
        show(ReviewUiState.Expired)

        compose.onNodeWithText("This review has expired").assertIsDisplayed()
    }
}
