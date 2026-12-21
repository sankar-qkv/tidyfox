package app.tidyfox.ui.photos.review

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.actions.photos.PhotoPlan
import app.tidyfox.actions.photos.PhotoBatchResult
import app.tidyfox.actions.photos.PhotoSafetyViolation
import app.tidyfox.ui.photos.overview.testFile
import app.tidyfox.ui.theme.TidyfoxTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhotoReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val toggled = mutableListOf<Long>()
    private var confirms = 0
    private var undos = 0

    private val plan = PhotoPlan.pickedByHand(listOf(testFile(1, 100, name = "IMG_beach.jpg"), testFile(2, 200)))

    private fun show(state: PhotoReviewUiState) = compose.setContent {
        TidyfoxTheme(dynamicColor = false) {
            PhotoReviewScreen(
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
        show(PhotoReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithText("2 of 2 files").assertIsDisplayed()
        assertThat(compose.onAllNodesWithText("Picked by you").fetchSemanticsNodes()).hasSize(2)
    }

    @Test
    fun tappingAFileUnticksIt() {
        show(PhotoReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithContentDescription("IMG_beach.jpg").performClick()

        assertThat(toggled).containsExactly(1L)
    }

    @Test
    fun confirmMovesTicked() {
        show(PhotoReviewUiState.Reviewing(plan.items, plan.ids))

        compose.onNodeWithText("Move to trash").performClick()

        assertThat(confirms).isEqualTo(1)
    }

    @Test
    fun nothingTickedMeansNothingToConfirm() {
        show(PhotoReviewUiState.Reviewing(plan.items, emptySet()))

        compose.onNodeWithText("Move to trash").assertIsNotEnabled()
    }

    @Test
    fun aRefusalIsExplained() {
        show(PhotoReviewUiState.Reviewing(plan.items, plan.ids, refusal = listOf(PhotoSafetyViolation.AlreadyTrashed(setOf(1)))))

        compose.onNodeWithText("Some of these files are already in the trash.").assertIsDisplayed()
    }

    @Test
    fun aHugeBatchAsksForASecondConfirmation() {
        show(PhotoReviewUiState.Reviewing(plan.items, plan.ids, askSecondConfirmation = true))

        compose.onNodeWithText("Move them all").assertIsDisplayed()
    }

    @Test
    fun afterTrashingTheUserCanUndo() {
        show(PhotoReviewUiState.Trashed(PhotoBatchResult("b", succeeded = 2, failed = 0, bytes = 300)))

        compose.onNodeWithText("Moved 2 files to trash").assertIsDisplayed()
        compose.onNodeWithText("Undo").performClick()

        assertThat(undos).isEqualTo(1)
    }

    @Test
    fun filesAndroidDidNotMoveAreReported() {
        show(PhotoReviewUiState.Trashed(PhotoBatchResult("b", succeeded = 1, failed = 1, bytes = 100)))

        compose.onNodeWithText("1 file could not be moved and is unchanged.").assertIsDisplayed()
    }

    @Test
    fun anExpiredReviewSaysNothingMoved() {
        show(PhotoReviewUiState.Expired)

        compose.onNodeWithText("This review has expired").assertIsDisplayed()
    }
}
