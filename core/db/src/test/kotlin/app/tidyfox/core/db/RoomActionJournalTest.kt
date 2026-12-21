package app.tidyfox.core.db

import androidx.room.Room
import app.cash.turbine.test
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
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
        target = JournalTarget.MEDIA,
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

        assertThat(journal.inState(JournalTarget.MEDIA, JournalState.PENDING).map { it.batchId }).containsExactly("a")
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

        journal.observe(JournalTarget.MEDIA, ActionType.TRASH, JournalState.APPLIED).test {
            assertThat(awaitItem().map { it.mediaId }).containsExactly(2L, 3L, 1L).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun fileEntry(batch: String, fileId: Long, type: ActionType = ActionType.ARCHIVE) = JournalEntry(
        batchId = batch,
        type = type,
        target = JournalTarget.FILE,
        fileId = fileId,
        displayName = "notes_$fileId.pdf",
        relativePath = "Documents/Sem 1",
        beforePath = "/storage/emulated/0/Documents/Sem 1/notes_$fileId.pdf",
        afterPath = "/storage/emulated/0/Tidyfox/.trash/$batch/$fileId/notes_$fileId.pdf",
        archivePath = "/storage/emulated/0/Archive/Sem-1.zip",
        archiveEntry = "notes_$fileId.pdf",
        restoredPath = "/storage/emulated/0/Documents/Sem 1/notes_$fileId (1).pdf",
        sha256 = "ab".repeat(32),
        dateModified = Instant.parse("2024-11-02T10:15:30Z"),
        sizeBytes = 2048,
        reason = ActionReason.PICKED_BY_HAND,
        state = JournalState.PENDING,
        createdAt = created,
    )

    @Test
    fun fileRowsKeepEveryPathHashAndDate() = runTest {
        val saved = journal.insert(listOf(fileEntry("f", 9))).single()

        assertThat(journal.batch("f")).containsExactly(saved)
        assertThat(saved.mediaId).isNull()
        assertThat(saved.uri).isNull()
    }

    @Test
    fun mediaAndFileRowsNeverMix() = runTest {
        journal.insert(listOf(entry("photos", 1), fileEntry("docs", 2, ActionType.TRASH)))

        assertThat(journal.inState(JournalTarget.MEDIA, JournalState.PENDING).map { it.batchId }).containsExactly("photos")
        assertThat(journal.inState(JournalTarget.FILE, JournalState.PENDING).map { it.batchId }).containsExactly("docs")
    }

    @Test
    fun observeByStatesListsAppliedAndUndoneBatches() = runTest {
        val saved = journal.insert(listOf(fileEntry("a", 1), fileEntry("b", 2), fileEntry("c", 3)))
        journal.update(
            listOf(
                saved[0].copy(state = JournalState.APPLIED, appliedAt = created),
                saved[1].copy(state = JournalState.UNDONE, appliedAt = created.plusSeconds(9), undoneAt = created.plusSeconds(10)),
                saved[2].copy(state = JournalState.CANCELLED),
            ),
        )

        journal.observe(JournalTarget.FILE, setOf(JournalState.APPLIED, JournalState.UNDONE)).test {
            assertThat(awaitItem().map { it.batchId }).containsExactly("b", "a").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun unsavedRowsCannotBeUpdated() = runTest {
        journal.update(listOf(entry("a", 1)))
    }
}
