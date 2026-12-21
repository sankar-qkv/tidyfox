package app.tidyfox.ui.photos.trash

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.actions.photos.PhotoTrashBatch
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import app.tidyfox.ui.theme.TidyfoxTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class PhotoTrashScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val trashedAt = Instant.parse("2026-12-21T09:00:00Z")
    private val restored = mutableListOf<String>()

    private fun entry(id: Long, size: Long) = JournalEntry(
        id = id,
        batchId = "batch",
        type = ActionType.TRASH,
        target = JournalTarget.MEDIA,
        mediaId = id,
        uri = "content://media/external_primary/images/media/$id",
        displayName = "IMG_$id.jpg",
        relativePath = "DCIM/Camera/",
        sizeBytes = size,
        reason = ActionReason.PICKED_BY_HAND,
        state = JournalState.APPLIED,
        createdAt = trashedAt,
        appliedAt = trashedAt,
    )

    private fun show(state: PhotoTrashUiState, now: Instant = trashedAt) = compose.setContent {
        TidyfoxTheme(dynamicColor = false) {
            PhotoTrashScreen(state = state, now = now, onBack = {}, onRestore = { restored += it }, onMessageShown = {})
        }
    }

    @Test
    fun anEmptyTrashSaysSo() {
        show(PhotoTrashUiState(batches = emptyList()))

        compose.onNodeWithText("Trash is empty").assertIsDisplayed()
    }

    @Test
    fun aBatchShowsItsSizeAndTimeLeft() {
        val batch = PhotoTrashBatch("batch", trashedAt, listOf(entry(1, 1_000_000), entry(2, 1_000_000)))

        show(PhotoTrashUiState(batches = listOf(batch)), now = trashedAt + Duration.ofDays(2))

        compose.onNodeWithText("2 files", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Deleted for good in 28 days").assertIsDisplayed()
    }

    @Test
    fun aBatchTrashedJustNowShowsTheFullThirtyDays() {
        val batch = PhotoTrashBatch("batch", trashedAt, listOf(entry(1, 10)))

        show(PhotoTrashUiState(batches = listOf(batch)), now = trashedAt + Duration.ofMinutes(5))

        compose.onNodeWithText("Deleted for good in 30 days").assertIsDisplayed()
    }

    @Test
    fun restoreActsOnTheWholeBatch() {
        show(PhotoTrashUiState(batches = listOf(PhotoTrashBatch("batch", trashedAt, listOf(entry(1, 10))))))

        compose.onNodeWithText("Restore").performClick()

        assertThat(restored).containsExactly("batch")
    }
}
