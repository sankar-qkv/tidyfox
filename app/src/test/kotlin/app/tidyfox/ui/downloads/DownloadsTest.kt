package app.tidyfox.ui.downloads

import androidx.lifecycle.SavedStateHandle
import app.tidyfox.actions.ActionOutcome
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FileSafetyViolation
import app.tidyfox.core.db.NotedFile
import app.tidyfox.core.model.ActionReason
import app.tidyfox.notify.DueReminder
import app.tidyfox.ui.FakeFileActionExecutor
import app.tidyfox.ui.FakeStorageRoots
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
class DownloadsTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val executor = FakeFileActionExecutor()
    private val drafts = FileDraftPlans()
    private val notifier = FakeNotifier()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun renaming() = Renaming(executor, FakeStorageRoots(listOf(temp.root, File("/storage/emulated/0"))), UnconfinedTestDispatcher())

    private fun TestScope.watch(state: StateFlow<*>) =
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher()).launch { state.collect {} }

    private fun keptUntil(id: Long, day: String) = NotedFile(received(id), keepUntil = LocalDate.parse(day))

    // Days

    @Test
    fun answeringSetsADayAndNotAnsweringNeverDoes() = runTest {
        val now = Instant.parse("2026-12-25T10:00:00Z")
        val notes = FakeFileNotes(NotedFile(received(1), now), NotedFile(received(2), now), NotedFile(received(3), now))
        val vm = NewFilesViewModel(notes, notifier, clockOn("2026-12-31"), renaming()).also { watch(it.uiState) }
        assertThat(vm.uiState.value.files).hasSize(3)

        vm.keepFor(1, KeepFor.SIX_MONTHS)
        vm.noDate(2)

        assertThat(notes[1].keepUntil).isEqualTo(LocalDate.parse("2027-06-30"))
        assertThat(notes[2].keepUntil).isNull()
        assertThat(notes[3].keepUntil).isNull()
        assertThat(vm.uiState.value.files.map { it.item.file.id }).containsExactly(3L)
        assertThat(executor.lastPlan).isNull()
    }

    @Test
    fun aReminderComesOnceOnTheDayAndMovesNothing() = runTest {
        val notes = FakeFileNotes(keptUntil(1, "2027-01-25"), keptUntil(2, "2027-03-01"), NotedFile(received(3)))

        DueReminder(notes, notifier, clockOn("2027-01-24")).remind()
        assertThat(notifier.reminders).isEmpty()
        DueReminder(notes, notifier, clockOn("2027-01-25")).remind()
        DueReminder(notes, notifier, clockOn("2027-01-26")).remind()
        assertThat(notifier.reminders).containsExactly(1)

        // A day passed unnoticed (phone off) still counts, and the older file is counted with it.
        DueReminder(notes, notifier, clockOn("2027-03-09")).remind()
        assertThat(notifier.reminders).containsExactly(1, 2).inOrder()
        assertThat(executor.lastPlan).isNull()
    }

    @Test
    fun aReminderTheUserCouldNotSeeIsTriedAgain() = runTest {
        val notes = FakeFileNotes(keptUntil(1, "2027-01-25"))
        notifier.allowed = false
        DueReminder(notes, notifier, clockOn("2027-01-25")).remind()
        notifier.allowed = true
        DueReminder(notes, notifier, clockOn("2027-01-26")).remind()

        assertThat(notifier.reminders).containsExactly(1)
    }

    @Test
    fun onlyDueFilesAreTickedAndNeverAFavoriteOrAChangedOne() = runTest {
        val favorite = received(3).let { it.copy(file = it.file.copy(isFavorite = true)) }
        val notes = FakeFileNotes(
            keptUntil(1, "2027-01-25"),
            keptUntil(2, "2027-01-20").copy(changedSinceSet = true),
            NotedFile(favorite, keepUntil = LocalDate.parse("2027-01-20")),
            keptUntil(4, "2027-02-01"),
            NotedFile(received(5)),
        )
        val vm = KeepUntilViewModel(notes, drafts, notifier, clockOn("2027-01-25"), SavedStateHandle()).also { watch(it.uiState) }

        assertThat(vm.uiState.value.due.map { it.id }).containsExactly(1L, 2L, 3L)
        assertThat(vm.uiState.value.later.map { it.id }).containsExactly(4L)
        assertThat(vm.uiState.value.selected).containsExactly(1L)

        vm.toggle(2)
        val plan = drafts.get(checkNotNull(vm.startReview()))!!
        assertThat(plan.ids).containsExactly(1L, 2L)
        assertThat(plan.items.map { it.reason }.distinct()).containsExactly(ActionReason.KEEP_DATE_PASSED)
        assertThat(executor.lastPlan).isNull()

        vm.toggle(1)
        vm.change(2, KeepFor.ONE_MONTH)
        assertThat(notes[2].keepUntil).isEqualTo(LocalDate.parse("2027-02-25"))
        assertThat(vm.startReview()).isNull()
    }

    // Names

    @Test
    fun suggestionsLeaveOutFavoritesReadOnlyFilesAndKeptNames() = runTest {
        val title = "Human Resource Management"
        val docs = listOf(
            received(1, title = title),
            received(2, title = title).let { it.copy(file = it.file.copy(isFavorite = true)) },
            received(3, title = title).let { it.copy(file = it.file.copy(path = "content://x/3")) },
            received(4, title = title),
            received(5, name = "HRM notes.pdf", title = title),
            received(6),
        )
        val notes = FakeFileNotes(NotedFile(docs[3], keepsName = true))

        val found = NameSuggestions(FakeDocuments(docs), notes).observe().first()

        assertThat(found.map { it.item.file.id to it.newName }).containsExactly(1L to "Human Resource Management.pdf")
    }

    @Test
    fun nothingIsRenamedBeforeTheUserConfirms() = runTest {
        val renaming = renaming()
        val file = received(1).file
        renaming.start(this, file, "Networks.pdf")
        testScheduler.advanceUntilIdle()
        assertThat(renaming.state.value.target?.name).isEqualTo("Networks")
        assertThat(executor.lastPlan).isNull()

        renaming.confirm(this, " Computer Networks ")
        testScheduler.advanceUntilIdle()
        assertThat(executor.lastPlan?.operation).isEqualTo(FileOperation.Rename(mapOf(1L to "Computer Networks.pdf")))
        val message = renaming.state.value.message as RenameUiState.Message.Renamed

        renaming.undo(this, message.batchId)
        testScheduler.advanceUntilIdle()
        assertThat(executor.undone).containsExactly("batch-1")
        assertThat(renaming.state.value.message).isEqualTo(RenameUiState.Message.Undone(worked = true))
    }

    @Test
    fun aTakenNameGetsANumber() = runTest {
        File(temp.root, "Networks.pdf").writeText("x")
        val file = received(1).file.copy(path = File(temp.root, "DOC-20261127-WA0001.pdf").path)
        val renaming = renaming()
        renaming.start(this, file, "Networks.pdf")
        testScheduler.advanceUntilIdle()

        assertThat(renaming.state.value.target?.name).isEqualTo("Networks (2)")
    }

    @Test
    fun aChatAppFileMovesToDocumentsInstead() = runTest {
        val file = received(1, folder = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents").file
        val renaming = renaming()
        renaming.start(this, file, "Networks.pdf")
        testScheduler.advanceUntilIdle()
        assertThat(renaming.state.value.target?.toDocuments).isTrue()

        renaming.confirm(this, "Networks")
        testScheduler.advanceUntilIdle()
        assertThat(executor.lastPlan?.operation)
            .isEqualTo(FileOperation.Move(File("/storage/emulated/0", "Documents").path, mapOf(1L to "Networks.pdf")))
    }

    @Test
    fun aRefusedNameKeepsTheDialogAndAFailureSaysSo() = runTest {
        val renaming = renaming()
        executor.nextOutcome = { ActionOutcome.Refused(listOf(FileSafetyViolation.InvalidName(setOf("a/b.pdf")))) }
        renaming.start(this, received(1).file, null)
        testScheduler.advanceUntilIdle()
        renaming.confirm(this, "a/b")
        testScheduler.advanceUntilIdle()
        assertThat(renaming.state.value.target?.refusal).hasSize(1)
        assertThat(renaming.state.value.target?.busy).isFalse()

        executor.nextOutcome = { ActionOutcome.Done(FileBatchResult("b", it.operation.type, 0, 1, 0)) }
        renaming.confirm(this, "ab")
        testScheduler.advanceUntilIdle()
        assertThat(renaming.state.value.message).isEqualTo(RenameUiState.Message.Failed)
    }
}
