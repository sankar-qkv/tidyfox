package app.tidyfox.ui.review

import androidx.lifecycle.SavedStateHandle
import app.tidyfox.actions.ActionOutcome
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.FileSafetyViolation
import app.tidyfox.actions.PlannedFile
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.ui.FakeFileActionExecutor
import app.tidyfox.ui.FakeFileScanScheduler
import app.tidyfox.ui.FakeStorageRoots
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
class ReviewViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val drafts = FileDraftPlans()
    private val executor = FakeFileActionExecutor()
    private val scheduler = FakeFileScanScheduler()
    private var clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(plan: FilePlan? = FilePlan.pickedByHand(FileOperation.Trash, listOf(docFile(1, 100), docFile(2, 200)))): ReviewViewModel {
        val planId = plan?.let(drafts::put) ?: "missing"
        return ReviewViewModel(
            SavedStateHandle(mapOf(ReviewViewModel.KEY_PLAN_ID to planId)),
            drafts, executor, FakeStorageRoots(listOf(temp.root)), scheduler, clock, UnconfinedTestDispatcher(),
        )
    }

    private val ReviewViewModel.reviewing get() = uiState.value as ReviewUiState.Reviewing

    @Test
    fun aMissingDraftShowsExpiredAndChangesNothing() {
        val vm = viewModel(plan = null)

        assertThat(vm.uiState.value).isEqualTo(ReviewUiState.Expired)
        vm.confirm()
        assertThat(executor.lastPlan).isNull()
    }

    @Test
    fun reviewOpensOnArchiveWithEveryFileTicked() {
        val vm = viewModel()

        assertThat(vm.reviewing.operation).isEqualTo(ReviewOperation.ARCHIVE)
        assertThat(vm.reviewing.ticked).containsExactly(1L, 2L)
        assertThat(vm.reviewing.tickedBytes).isEqualTo(300)
        assertThat(vm.reviewing.zipName).isEqualTo("Tidyfox 2026-12-21")
    }

    @Test
    fun theZipIsNamedAfterThePhonesOwnDay() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        try {
            clock = Clock.fixed(Instant.parse("2026-12-24T23:00:00Z"), ZoneOffset.UTC)
            assertThat(viewModel().reviewing.zipName).isEqualTo("Tidyfox 2026-12-25")
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun copiesOpenOnTrashAndOldNotesOnAnArchiveNamedAfterTheSubject() {
        fun plan(reason: ActionReason, title: String?) =
            FilePlan(FileOperation.Trash, listOf(PlannedFile(docFile(1, 100), reason, pickedByHand = false)), title = title)

        assertThat(viewModel(plan(ActionReason.COPY, null)).reviewing.operation).isEqualTo(ReviewOperation.TRASH)
        val old = viewModel(plan(ActionReason.OLD_SUBJECT, "SQL · I/O: Keys?")).reviewing
        assertThat(old.operation).isEqualTo(ReviewOperation.ARCHIVE)
        assertThat(old.zipName).isEqualTo("SQL I O Keys")
        assertThat(old.reasons).containsExactly(1L, ActionReason.OLD_SUBJECT)
    }

    @Test
    fun theSuggestedZipNameNeverClashesWithAnExistingZip() {
        File(temp.root, "Archive").mkdirs()
        File(temp.root, "Archive/Tidyfox 2026-12-21.zip").writeText("x")

        assertThat(viewModel().reviewing.zipName).isEqualTo("Tidyfox 2026-12-21 (2)")
    }

    @Test
    fun archiveSendsOnlyTickedFilesIntoAZipInTheArchiveFolder() {
        val vm = viewModel()
        vm.toggle(1)
        vm.setZipName("DBMS 2024")

        vm.confirm()

        val plan = executor.lastPlan!!
        assertThat(plan.ids).containsExactly(2L)
        assertThat(plan.operation).isEqualTo(FileOperation.Archive(File(temp.root, "Archive/DBMS 2024.zip").path))
        assertThat(vm.uiState.value).isInstanceOf(ReviewUiState.Done::class.java)
        assertThat(scheduler.scans).isEqualTo(1)
    }

    @Test
    fun trashCanBeChosenInstead() {
        val vm = viewModel()
        vm.setOperation(ReviewOperation.TRASH)

        vm.confirm()

        assertThat(executor.lastPlan!!.operation).isEqualTo(FileOperation.Trash)
    }

    @Test
    fun aBigBatchAsksASecondTimeThenGoesAhead() {
        executor.nextOutcome = { plan ->
            if (executor.lastSecondConfirmation) ActionOutcome.Done(app.tidyfox.actions.FileBatchResult("b", plan.operation.type, 2, 0, 300))
            else ActionOutcome.NeedsSecondConfirmation(600, 300)
        }
        val vm = viewModel()

        vm.confirm()
        assertThat(vm.reviewing.secondConfirmation).isEqualTo(ReviewUiState.SecondConfirmation(600, 300))

        vm.confirm(secondConfirmationGiven = true)
        assertThat(vm.uiState.value).isInstanceOf(ReviewUiState.Done::class.java)
    }

    @Test
    fun aRefusalIsShownAndNothingIsDone() {
        executor.nextOutcome = { ActionOutcome.Refused(listOf(FileSafetyViolation.DestinationTaken(setOf("x")))) }
        val vm = viewModel()

        vm.confirm()

        assertThat(vm.reviewing.refusal).containsExactly(FileSafetyViolation.DestinationTaken(setOf("x")))
        assertThat(vm.reviewing.busy).isFalse()
    }

    @Test
    fun undoAfterwardsReversesTheBatch() {
        val vm = viewModel()
        vm.confirm()

        vm.undo()

        assertThat(executor.undone).containsExactly("batch-1")
        assertThat(vm.uiState.value).isInstanceOf(ReviewUiState.Undone::class.java)
    }

    @Test
    fun nothingCanBeConfirmedWithEveryFileUnticked() {
        val vm = viewModel()
        vm.toggle(1)
        vm.toggle(2)

        vm.confirm()

        assertThat(executor.lastPlan).isNull()
    }

    @Test
    fun aMoveKeepsBothFilesWhenTheNameIsTaken() {
        File(temp.root, "Documents/Physics").mkdirs()
        File(temp.root, "Documents/Physics/a.pdf").writeText("x")
        val files = listOf(docFile(1, name = "a.pdf"), docFile(2, name = "A.pdf"), docFile(3, name = "b.pdf"))
        val vm = viewModel(FilePlan.pickedByHand(FileOperation.Move("Documents/Physics"), files))
        assertThat(vm.reviewing.choices).containsExactly(ReviewOperation.MOVE)

        vm.confirm()

        val move = executor.lastPlan!!.operation as FileOperation.Move
        assertThat(move.toFolder).isEqualTo(File(temp.root, "Documents/Physics").path)
        assertThat(move.newNames[1]).isEqualTo("a (2).pdf")
        assertThat(move.newNames[2]!!.lowercase()).isEqualTo("a (3).pdf")
        assertThat(move.newNames[3]).isEqualTo("b.pdf")
    }

    @Test
    fun aMoveNeedsAFolderName() {
        val vm = viewModel(FilePlan.pickedByHand(FileOperation.Move("Documents/Physics"), listOf(docFile(1))))

        vm.setFolder("  ")

        assertThat(vm.reviewing.canConfirm).isFalse()
    }

    @Test
    fun reviewStartsOnWhatTheUserAskedFor() {
        val plan = FilePlan.pickedByHand(FileOperation.Trash, listOf(docFile(1)))

        assertThat(viewModel(plan.copy(asked = ActionType.TRASH)).reviewing.operation).isEqualTo(ReviewOperation.TRASH)
        assertThat(viewModel(plan.copy(asked = ActionType.ARCHIVE)).reviewing.operation).isEqualTo(ReviewOperation.ARCHIVE)
    }
}
