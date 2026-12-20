package app.tidyfox.core.db

import androidx.room.Room
import app.cash.turbine.test
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomActionJournalTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var journal: ActionJournal

    private val created = Instant.parse("2026-12-21T09:00:00Z")

    private fun entry(batch: String, mediaId: Long, state: JournalState = JournalState.PENDING) = JournalEntry(
        batchId = batch,
        type = ActionType.TRASH,
        mediaId = mediaId,
        uri = "content://media/external_primary/images/media/$mediaId",
        displayName = "IMG_$mediaId.jpg",
        relativePath = "DCIM/Camera/",
        sizeBytes = mediaId * 100,
        reason = ActionReason.PICKED_BY_HAND,
        state = state,
        createdAt = created,
    )

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        journal = RoomActionJournal(db)
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun insertAssignsIdsAndKeepsEveryField() = runTest {
        val saved = journal.insert(listOf(entry("a", 1), entry("a", 2)))

        assertThat(saved.map { it.id }.all { it > 0 }).isTrue()
        assertThat(journal.batch("a")).isEqualTo(saved)
    }

    @Test
    fun updateChangesStateAndTimes() = runTest {
        val saved = journal.insert(listOf(entry("a", 1))).single()
        val applied = saved.copy(state = JournalState.APPLIED, appliedAt = created.plusSeconds(5))

        journal.update(listOf(applied))

        assertThat(journal.batch("a")).containsExactly(applied)
    }

    @Test
    fun batchesAreKeptApart() = runTest {
        journal.insert(listOf(entry("a", 1), entry("b", 2)))

        assertThat(journal.batch("a").map { it.mediaId }).containsExactly(1L)
        assertThat(journal.batch("b").map { it.mediaId }).containsExactly(2L)
    }

    @Test
    fun inStateFindsLeftoverPendingRows() = runTest {
        val saved = journal.insert(listOf(entry("a", 1), entry("b", 2)))
        journal.update(listOf(saved[1].copy(state = JournalState.APPLIED, appliedAt = created)))

        assertThat(journal.inState(JournalState.PENDING).map { it.batchId }).containsExactly("a")
    }

    @Test
    fun observeListsAppliedTrashNewestBatchFirst() = runTest {
        val saved = journal.insert(listOf(entry("old", 1), entry("new", 2), entry("new", 3), entry("gone", 4)))
        journal.update(
            listOf(
                saved[0].copy(state = JournalState.APPLIED, appliedAt = created),
                saved[1].copy(state = JournalState.APPLIED, appliedAt = created.plusSeconds(60)),
                saved[2].copy(state = JournalState.APPLIED, appliedAt = created.plusSeconds(60)),
                saved[3].copy(state = JournalState.UNDONE, appliedAt = created, undoneAt = created.plusSeconds(1)),
            ),
        )

        journal.observe(ActionType.TRASH, JournalState.APPLIED).test {
            assertThat(awaitItem().map { it.mediaId }).containsExactly(2L, 3L, 1L).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun unsavedRowsCannotBeUpdated() = runTest {
        journal.update(listOf(entry("a", 1)))
    }
}
