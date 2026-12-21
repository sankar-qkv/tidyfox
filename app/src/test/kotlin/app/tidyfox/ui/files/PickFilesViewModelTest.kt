package app.tidyfox.ui.files

import androidx.lifecycle.SavedStateHandle
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.ui.FakeFileIndex
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PickFilesViewModelTest {

    private val drafts = FileDraftPlans()
    private val index = FakeFileIndex(
        listOf(docFile(1, 100), docFile(2, 200, name = "os.pptx"), docFile(3, 5).copy(path = "content://tree/x/document/3")),
    )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun selectionBecomesADraftPlanOfPickedFiles() = runTest {
        val vm = PickFilesViewModel(index, drafts, SavedStateHandle())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        vm.toggle(1)
        vm.toggle(2)
        vm.toggle(2)

        val planId = vm.startReview()!!

        val plan = drafts.get(planId)!!
        assertThat(plan.ids).containsExactly(1L)
        assertThat(plan.items.single().pickedByHand).isTrue()
    }

    @Test
    fun filesFromPickedFoldersAreNotOffered() = runTest {
        val vm = PickFilesViewModel(index, drafts, SavedStateHandle())

        val state = vm.uiState.first { !it.loading }

        assertThat(state.files.map { it.id }).containsExactly(1L, 2L)
    }

    @Test
    fun theKindFilterNarrowsTheList() = runTest {
        val vm = PickFilesViewModel(index, drafts, SavedStateHandle())
        vm.showKind(FileKind.SLIDES)

        assertThat(vm.uiState.first { !it.loading }.shown.map { it.name }).containsExactly("os.pptx")
    }

    @Test
    fun nothingSelectedMeansNoReview() = runTest {
        val vm = PickFilesViewModel(index, drafts, SavedStateHandle())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

        assertThat(vm.startReview()).isNull()
    }
}
