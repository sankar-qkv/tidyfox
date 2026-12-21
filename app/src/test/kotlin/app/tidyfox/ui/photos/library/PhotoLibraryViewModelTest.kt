package app.tidyfox.ui.photos.library

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import app.tidyfox.actions.photos.PhotoDraftPlans
import app.tidyfox.core.model.ActionReason
import app.tidyfox.ui.photos.overview.FakeMediaIndex
import app.tidyfox.ui.photos.overview.testFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
class PhotoLibraryViewModelTest {

    private val index = FakeMediaIndex()
    private val drafts = PhotoDraftPlans()
    private val savedState = SavedStateHandle()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        index.library.value = listOf(testFile(1, 100), testFile(2, 200), testFile(3, 300))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun PhotoLibraryViewModel.ready(): PhotoLibraryUiState.Ready {
        var ready: PhotoLibraryUiState.Ready? = null
        uiState.test {
            while (ready == null) ready = awaitItem() as? PhotoLibraryUiState.Ready
            cancelAndIgnoreRemainingEvents()
        }
        return ready!!
    }

    @Test
    fun tickingAndUntickingUpdatesTheSelectionAndTotal() = runTest {
        val vm = PhotoLibraryViewModel(index, drafts, savedState)
        vm.uiState.test {
            awaitItem()
            vm.toggle(1)
            vm.toggle(3)
            vm.toggle(1)
            cancelAndIgnoreRemainingEvents()
        }

        val state = vm.ready()
        assertThat(state.selected).containsExactly(3L)
        assertThat(state.selectedBytes).isEqualTo(300)
    }

    @Test
    fun theSelectionSurvivesInSavedState() = runTest {
        PhotoLibraryViewModel(index, drafts, savedState).toggle(2)

        assertThat(PhotoLibraryViewModel(index, drafts, savedState).ready().selected).containsExactly(2L)
    }

    @Test
    fun filesThatDisappearDropOutOfTheSelection() = runTest {
        val vm = PhotoLibraryViewModel(index, drafts, savedState)
        vm.toggle(1)
        vm.toggle(2)
        index.library.value = listOf(testFile(2, 200))

        assertThat(vm.ready().selected).containsExactly(2L)
    }

    @Test
    fun reviewHandsAHandPickedPlanToTheReviewScreen() = runTest {
        val vm = PhotoLibraryViewModel(index, drafts, savedState)
        vm.uiState.test {
            awaitItem()
            vm.toggle(1)
            vm.toggle(2)
            awaitItem()
            val planId = checkNotNull(vm.startReview())
            val plan = checkNotNull(drafts.get(planId))
            assertThat(plan.ids).containsExactly(1L, 2L)
            assertThat(plan.items.all { it.pickedByHand && it.reason == ActionReason.PICKED_BY_HAND }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun noReviewWithNothingTicked() = runTest {
        val vm = PhotoLibraryViewModel(index, drafts, savedState)
        vm.ready()

        assertThat(vm.startReview()).isNull()
    }
}
