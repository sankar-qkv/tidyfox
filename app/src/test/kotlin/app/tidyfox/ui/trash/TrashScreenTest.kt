package app.tidyfox.ui.trash

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.tidyfox.actions.FileBatch
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Duration
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class TrashScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val at = Instant.parse("2026-12-21T09:00:00Z")

    private fun entry(id: Long, type: ActionType) = JournalEntry(
        id = id, batchId = type.name, type = type, target = JournalTarget.FILE, fileId = id,
        displayName = "notes$id.pdf", relativePath = "Documents", beforePath = "/s/Documents/notes$id.pdf",
        afterPath = "/s/Tidyfox/.trash/x/$id/notes$id.pdf", archivePath = if (type == ActionType.ARCHIVE) "/s/Archive/DBMS-2024.zip" else null,
        sizeBytes = 1000, reason = ActionReason.PICKED_BY_HAND, state = JournalState.APPLIED, createdAt = at, appliedAt = at,
    )

    @Test
    fun eachBatchShowsWhatHappensAndCanBeUndone() {
        val undone = mutableListOf<String>()
        val state = TrashUiState(
            batches = listOf(
                FileBatch("ARCHIVE", ActionType.ARCHIVE, at, listOf(entry(1, ActionType.ARCHIVE), entry(2, ActionType.ARCHIVE))),
                FileBatch("TRASH", ActionType.TRASH, at, listOf(entry(3, ActionType.TRASH))),
            ),
            now = at.plusSeconds(60),
            loading = false,
        )
        compose.setContent { TrashScreen(state, {}, { undone += it }, {}) }

        compose.onNodeWithText("DBMS-2024.zip").assertIsDisplayed()
        compose.onNodeWithText("The zip stays. The originals are kept in the trash for 30 more days.").assertIsDisplayed()
        compose.onNodeWithText("Unarchive").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Restore"))
        compose.onNodeWithText("Deleted for good in 30 days").assertIsDisplayed()
        compose.onNodeWithText("Restore").performClick()

        assertThat(undone).containsExactly("ARCHIVE", "TRASH").inOrder()
    }

    @Test
    fun daysLeftRoundUp() {
        val purge = at.plus(Duration.ofDays(30))
        assertThat(daysLeft(purge, at)).isEqualTo(30)
        assertThat(daysLeft(purge, at.plusSeconds(60))).isEqualTo(30)
        assertThat(daysLeft(purge, purge.minusSeconds(3600))).isEqualTo(1)
        assertThat(daysLeft(purge, purge.plusSeconds(10))).isEqualTo(0)
    }
}
