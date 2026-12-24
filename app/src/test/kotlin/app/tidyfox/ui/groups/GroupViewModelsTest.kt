package app.tidyfox.ui.groups

import androidx.lifecycle.SavedStateHandle
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileKeepGroup
import app.tidyfox.core.db.CopyFile
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.CopySetFiles
import app.tidyfox.core.db.SubjectFiles
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
@RunWith(RobolectricTestRunner::class)
class GroupViewModelsTest {

    private val drafts = FileDraftPlans()
    private val clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun doc(file: FileItem) = IndexedDoc(file, null)

    private fun set(keep: Long, vararg copies: FileItem) =
        CopySetFiles(doc(docFile(keep)), copies.map { CopyFile(doc(it), CopyMatch.SAME_TEXT, 0) })

    private fun TestScope.watch(state: StateFlow<*>) = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher()).launch { state.collect {} }

    private fun TestScope.copies(vararg sets: CopySetFiles) =
        CopiesViewModel(FakeGroupIndex(sets = sets.toList()), drafts, SavedStateHandle()).also { watch(it.uiState) }

    @Test
    fun nothingIsTickedUntilTheUserTicksIt() = runTest {
        val vm = copies(set(1, docFile(2), docFile(3)))

        assertThat(vm.uiState.value.selected).isEmpty()
        assertThat(vm.startReview()).isNull()
    }

    @Test
    fun selectAllTicksOnlyCopiesThatMayGo() = runTest {
        val vm = copies(set(1, docFile(2), docFile(3).copy(isFavorite = true), docFile(4).copy(path = "content://x/4")), set(5, docFile(6)))

        vm.selectSuggested()

        assertThat(vm.uiState.value.selected).containsExactly(2L, 6L)
        val plan = drafts.get(vm.startReview()!!)!!
        assertThat(plan.ids).containsExactly(2L, 6L)
        assertThat(plan.items.map { it.reason }.distinct()).containsExactly(ActionReason.COPY)
        assertThat(plan.keepGroups).containsExactly(FileKeepGroup(setOf(1, 2, 3, 4)), FileKeepGroup(setOf(5, 6)))
    }

    @Test
    fun oneFileOfASetAlwaysStays() = runTest {
        val vm = copies(set(1, docFile(2)))

        vm.toggle(docFile(1))
        vm.toggle(docFile(2))

        assertThat(vm.uiState.value.selected).containsExactly(1L)
    }

    private fun SubjectFiles.viewModel(index: FakeGroupIndex = FakeGroupIndex(listOf(this))) = SubjectViewModel(
        SavedStateHandle(mapOf(SubjectViewModel.KEY_SUBJECT_ID to subject.id)), index, drafts, GroupCheck(RuntimeEnvironment.getApplication()), clock,
    )

    @Test
    fun onlyAnOldSubjectIsOfferedForReviewAndFavoritesStay() = runTest {
        val files = listOf(doc(docFile(1)), doc(docFile(2).copy(isFavorite = true)))
        val old = SubjectFiles(subject(9, "SQL · Keys", newest = "2025-12-24"), files).viewModel().also { watch(it.uiState) }
        val current = SubjectFiles(subject(8, "Networks", newest = "2025-12-26"), files).viewModel().also { watch(it.uiState) }

        val plan = drafts.get(old.startReview()!!)!!
        assertThat(plan.ids).containsExactly(1L)
        assertThat(plan.title).isEqualTo("SQL · Keys")
        assertThat(current.startReview()).isNull()
    }

    @Test
    fun oldNotesListsOnlySubjectsUnchangedForAYear() = runTest {
        val index = FakeGroupIndex(
            listOf(subject(1, "A", "2026-01-05"), subject(2, "B", "2025-01-05"), subject(3, "C", "2024-09-05")).map { SubjectFiles(it, emptyList()) },
        )
        val all = SubjectsViewModel(SavedStateHandle(), index, clock).also { watch(it.uiState) }
        val old = SubjectsViewModel(SavedStateHandle(mapOf(SubjectsViewModel.KEY_OLD_ONLY to true)), index, clock).also { watch(it.uiState) }

        assertThat(all.uiState.value.subjects.map { it.id }).containsExactly(1L, 2L, 3L)
        assertThat(old.uiState.value.subjects.map { it.id }).containsExactly(3L, 2L).inOrder()
    }

    @Test
    fun marksOfTheGroupCheckAreKept() {
        val context = RuntimeEnvironment.getApplication()
        GroupCheck(context).run {
            toggleWrong(4)
            toggleWrong(5)
            toggleWrong(5)
            toggleChecked(9)
        }

        assertThat(GroupCheck(context).marks.value).isEqualTo(GroupCheck.Marks(setOf(4), setOf(9)))
    }
}
