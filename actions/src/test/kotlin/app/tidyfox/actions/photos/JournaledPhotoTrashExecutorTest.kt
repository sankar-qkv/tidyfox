package app.tidyfox.actions.photos

import app.cash.turbine.test
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.photo.MediaItem
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JournaledPhotoTrashExecutorTest {

    private val gateway = FakeGateway()
    private val journal = InMemoryJournal()
    private val index = InMemoryIndex()
    private val clock = MutableClock()

    private fun executor(dispatcher: CoroutineDispatcher) =
        JournaledPhotoTrashExecutor(gateway, journal, index, clock, dispatcher)

    /** Puts files on the "phone" and in the index, none trashed. */
    private fun onPhone(vararg files: MediaItem): List<MediaItem> {
        files.forEach {
            gateway.trashed[it.uri] = false
            index.items[it.id] = it
        }
        return files.toList()
    }

    private fun states() = journal.all.map { it.state }

    @Test
    fun aRefusedPlanJournalsNothingAndOpensNoDialog() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))

        val start = exec.startTrash(PhotoPlan(emptyList()))

        assertThat(start).isInstanceOf(PhotoTrashStart.Refused::class.java)
        assertThat(journal.all).isEmpty()
        assertThat(gateway.requests).isEmpty()
    }

    @Test
    fun aHugeBatchAsksForASecondConfirmationBeforeAnything() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(*(1L..2_001L).map { media(it, sizeBytes = 1) }.toTypedArray())

        val first = exec.startTrash(PhotoPlan.pickedByHand(files))
        assertThat(first).isEqualTo(PhotoTrashStart.NeedsSecondConfirmation(2_001, 2_001))
        assertThat(journal.all).isEmpty()

        val second = exec.startTrash(PhotoPlan.pickedByHand(files), secondConfirmationGiven = true)
        assertThat(second).isInstanceOf(PhotoTrashStart.NeedsConsent::class.java)
    }

    @Test
    fun theJournalIsWrittenBeforeAndroidIsAsked() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1), media(2))
        var journalWhenAsked = emptyList<JournalState>()
        gateway.onRequest = { journalWhenAsked = states() }

        val start = exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent

        assertThat(journalWhenAsked).containsExactly(JournalState.PENDING, JournalState.PENDING)
        assertThat(start.request.fileCount).isEqualTo(2)
        assertThat(gateway.requests.single()).isEqualTo(files.map { it.uri } to true)
    }

    @Test
    fun confirmedTrashIsRecordedAndShownAtOnce() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1, sizeBytes = 300), media(2, sizeBytes = 700))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId

        gateway.userConfirms()
        val result = exec.finishTrash(batch, consentGiven = true)

        assertThat(result).isEqualTo(PhotoBatchResult(batch, succeeded = 2, failed = 0, bytes = 1_000))
        assertThat(states()).containsExactly(JournalState.APPLIED, JournalState.APPLIED)
        assertThat(journal.all.all { it.appliedAt == clock.now }).isTrue()
        assertThat(index.items.values.all { it.isTrashed }).isTrue()
    }

    @Test
    fun sayingNoInTheDialogChangesNothing() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId

        val result = exec.finishTrash(batch, consentGiven = false)

        assertThat(result.succeeded).isEqualTo(0)
        assertThat(states()).containsExactly(JournalState.CANCELLED)
        assertThat(index.items.getValue(1).isTrashed).isFalse()
    }

    @Test
    fun resultsComeFromMediaStoreNotFromTheDialogAnswer() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1), media(2))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId

        gateway.trashed[files[0].uri] = true // Android trashed only the first file
        val result = exec.finishTrash(batch, consentGiven = true)

        assertThat(result.succeeded).isEqualTo(1)
        assertThat(result.failed).isEqualTo(1)
        assertThat(states()).containsExactly(JournalState.APPLIED, JournalState.FAILED).inOrder()
    }

    @Test
    fun whenNoDialogCanBeShownTheBatchIsMarkedFailed() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1))
        gateway.failRequests = true

        val error = runCatching { exec.startTrash(PhotoPlan.pickedByHand(files)) }.exceptionOrNull()

        assertThat(error).isInstanceOf(IllegalStateException::class.java)
        assertThat(states()).containsExactly(JournalState.FAILED)
    }

    @Test
    fun finishingTwiceIsHarmless() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId
        gateway.userConfirms()
        exec.finishTrash(batch, consentGiven = true)

        val again = exec.finishTrash(batch, consentGiven = true)

        assertThat(again.succeeded).isEqualTo(0)
        assertThat(states()).containsExactly(JournalState.APPLIED)
    }

    @Test
    fun trashThenRestoreLeavesTheIndexIdentical() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1), media(2, isFavorite = true), media(3))
        val before = index.items.toMap()

        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId
        gateway.userConfirms()
        exec.finishTrash(batch, consentGiven = true)
        val restore = exec.startRestore(batch)!!
        gateway.userConfirms()
        val result = exec.finishRestore(restore.batchId, consentGiven = true)

        assertThat(result.succeeded).isEqualTo(3)
        assertThat(index.items).isEqualTo(before)
        assertThat(states().distinct()).containsExactly(JournalState.UNDONE)
        assertThat(journal.all.all { it.undoneAt == clock.now }).isTrue()
    }

    @Test
    fun aDeclinedRestoreKeepsTheBatchRestorable() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId
        gateway.userConfirms()
        exec.finishTrash(batch, consentGiven = true)

        exec.startRestore(batch)
        val result = exec.finishRestore(batch, consentGiven = false)

        assertThat(result.succeeded).isEqualTo(0)
        assertThat(states()).containsExactly(JournalState.APPLIED)
    }

    @Test
    fun aBatchWithNothingLeftToRestoreOpensNoDialog() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))

        assertThat(exec.startRestore("unknown")).isNull()
        assertThat(gateway.requests).isEmpty()
    }

    @Test
    fun reconcileFinishesABatchConfirmedJustBeforeACrash() = runTest {
        val files = onPhone(media(1), media(2))
        val crashed = executor(StandardTestDispatcher(testScheduler))
        crashed.startTrash(PhotoPlan.pickedByHand(files))
        gateway.trashed[files[0].uri] = true // trashed; the app died before recording it

        // A new process: a fresh executor with no open dialogs.
        val changed = executor(StandardTestDispatcher(testScheduler)).reconcile(canSeeAllMedia = true)

        assertThat(changed).isEqualTo(2)
        assertThat(states()).containsExactly(JournalState.APPLIED, JournalState.CANCELLED).inOrder()
        assertThat(index.items.getValue(1).isTrashed).isTrue()
    }

    @Test
    fun reconcileLeavesABatchWithAnOpenDialogAlone() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        exec.startTrash(PhotoPlan.pickedByHand(onPhone(media(1))))

        assertThat(exec.reconcile(canSeeAllMedia = true)).isEqualTo(0)
        assertThat(states()).containsExactly(JournalState.PENDING)
    }

    @Test
    fun reconcileNoticesFilesRestoredOrEmptiedElsewhere() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1), media(2))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId
        gateway.userConfirms()
        exec.finishTrash(batch, consentGiven = true)

        gateway.trashed[files[0].uri] = false // restored in the Gallery app
        gateway.trashed.remove(files[1].uri) // emptied after 30 days
        exec.reconcile(canSeeAllMedia = true)

        assertThat(states()).containsExactly(JournalState.UNDONE, JournalState.EXPIRED).inOrder()
        assertThat(index.items.getValue(1).isTrashed).isFalse()
    }

    @Test
    fun underLimitedAccessAMissingFileProvesNothing() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1))
        val batch = (exec.startTrash(PhotoPlan.pickedByHand(files)) as PhotoTrashStart.NeedsConsent).request.batchId
        gateway.userConfirms()
        exec.finishTrash(batch, consentGiven = true)
        gateway.trashed.remove(files[0].uri)

        assertThat(exec.reconcile(canSeeAllMedia = false)).isEqualTo(0)
        assertThat(states()).containsExactly(JournalState.APPLIED)
    }

    @Test
    fun trashListsRestorableBatchesNewestFirst() = runTest {
        val exec = executor(StandardTestDispatcher(testScheduler))
        val files = onPhone(media(1), media(2), media(3))
        suspend fun trash(vararg picked: MediaItem): String {
            val id = (exec.startTrash(PhotoPlan.pickedByHand(picked.toList())) as PhotoTrashStart.NeedsConsent).request.batchId
            gateway.userConfirms()
            exec.finishTrash(id, consentGiven = true)
            return id
        }
        val older = trash(files[0])
        clock.now = clock.now.plusSeconds(60)
        val newer = trash(files[1], files[2])

        exec.observeTrash().test {
            val batches = awaitItem()
            assertThat(batches.map { it.batchId }).containsExactly(newer, older).inOrder()
            assertThat(batches.first().fileCount).isEqualTo(2)
            assertThat(batches.first().expiresAt).isEqualTo(clock.now.plus(PhotoTrashBatch.TRASH_RETENTION))
            cancelAndIgnoreRemainingEvents()
        }
    }
}
