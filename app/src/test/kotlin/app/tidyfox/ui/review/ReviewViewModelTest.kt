package app.tidyfox.ui.review

import androidx.lifecycle.SavedStateHandle
import app.tidyfox.actions.ActionPlan
import app.tidyfox.actions.DraftPlans
import app.tidyfox.actions.SafetyViolation
import app.tidyfox.core.model.ActionReason
import app.tidyfox.scanner.work.ScanScheduler
import app.tidyfox.ui.FakeActionExecutor
import app.tidyfox.ui.home.FakeScanScheduler
import app.tidyfox.ui.home.testFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
@RunWith(RobolectricTestRunner::class)
class ReviewViewModelTest {

    private val drafts = DraftPlans()
    private val executor = FakeActionExecutor()
    private val scheduler = CountingScanScheduler()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(plan: ActionPlan? = ActionPlan.pickedByHand(listOf(testFile(1, 100), testFile(2, 200)))): ReviewViewModel {
        val planId = plan?.let(drafts::put) ?: "missing"
        return ReviewViewModel(SavedStateHandle(mapOf(ReviewViewModel.KEY_PLAN_ID to planId)), drafts, executor, scheduler)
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
    fun everyFileStartsTicked() {
        val vm = viewModel()

        assertThat(vm.reviewing.ticked).containsExactly(1L, 2L)
        assertThat(vm.reviewing.tickedBytes).isEqualTo(300)
    }

    @Test
    fun onlyTickedFilesAreSent() {
        val vm = viewModel()
        vm.toggle(1)

        vm.confirm()

        assertThat(executor.lastPlan?.ids).containsExactly(2L)
        assertThat(vm.consent.value?.fileCount).isEqualTo(1)
    }

    @Test
    fun confirmingInAndroidsDialogShowsTheResultAndRescans() {
        val vm = viewModel()
        vm.confirm()
        vm.onConsentLaunched()
        assertThat(vm.consent.value).isNull()

        vm.onConsentResult(granted = true)

        val trashed = vm.uiState.value as ReviewUiState.Trashed
        assertThat(trashed.result.succeeded).isEqualTo(2)
        assertThat(trashed.result.bytes).isEqualTo(300)
        assertThat(scheduler.scans).isEqualTo(1)
    }

    @Test
    fun decliningInAndroidsDialogReturnsToReviewUnchanged() {
        val vm = viewModel()
        vm.confirm()

        vm.onConsentResult(granted = false)

        assertThat(vm.reviewing.busy).isFalse()
        assertThat(vm.reviewing.failed).isFalse()
        assertThat(vm.reviewing.ticked).containsExactly(1L, 2L)
        assertThat(scheduler.scans).isEqualTo(0)
    }

    @Test
    fun whenAndroidMovesNothingTheUserIsTold() {
        executor.trashSucceeds = false
        val vm = viewModel()
        vm.confirm()

        vm.onConsentResult(granted = true)

        assertThat(vm.reviewing.failed).isTrue()
    }

    @Test
    fun aRefusedPlanShowsWhy() {
        val vm = viewModel(ActionPlan.pickedByHand(listOf(testFile(1, 100).copy(isTrashed = true))))

        vm.confirm()

        assertThat(vm.reviewing.refusal).containsExactly(SafetyViolation.AlreadyTrashed(setOf(1L)))
        assertThat(vm.consent.value).isNull()
    }

    @Test
    fun aHugeBatchAsksTwice() {
        val vm = viewModel(ActionPlan.pickedByHand((1L..2_001L).map { testFile(it, 1) }))

        vm.confirm()
        assertThat(vm.reviewing.askSecondConfirmation).isTrue()
        assertThat(vm.consent.value).isNull()

        vm.confirmLargeBatch()
        assertThat(vm.consent.value?.fileCount).isEqualTo(2_001)
    }

    @Test
    fun undoRestoresTheWholeBatch() {
        val vm = viewModel()
        vm.confirm()
        vm.onConsentResult(granted = true)

        vm.undo()
        assertThat(vm.consent.value).isNotNull()
        vm.onConsentResult(granted = true)

        assertThat((vm.uiState.value as ReviewUiState.Undone).result.succeeded).isEqualTo(2)
        assertThat(scheduler.scans).isEqualTo(2)
    }

    @Test
    fun decliningTheUndoKeepsTheTrashedResult() {
        val vm = viewModel()
        vm.confirm()
        vm.onConsentResult(granted = true)
        vm.undo()

        vm.onConsentResult(granted = false)

        assertThat((vm.uiState.value as ReviewUiState.Trashed).undoing).isFalse()
    }

    @Test
    fun reasonsTravelWithTheFiles() {
        assertThat(viewModel().reviewing.items.map { it.reason }.distinct()).containsExactly(ActionReason.PICKED_BY_HAND)
    }

    private class CountingScanScheduler : ScanScheduler by FakeScanScheduler() {
        var scans = 0
        override fun scanNow(forceFull: Boolean) {
            scans++
        }
    }
}
