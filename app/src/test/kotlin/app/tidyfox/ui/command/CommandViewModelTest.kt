package app.tidyfox.ui.command

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import app.tidyfox.R
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.analyzers.command.Refusal
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.index.CommandFinder
import app.tidyfox.index.CommandMatches
import app.tidyfox.index.FoundFile
import app.tidyfox.index.WhyFound
import app.tidyfox.ui.FakeFileActionExecutor
import app.tidyfox.ui.FakeStorageRoots
import app.tidyfox.ui.docFile
import app.tidyfox.ui.downloads.Renaming
import app.tidyfox.ui.groups.subject
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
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
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CommandViewModelTest {

    private class FakeFinder : CommandFinder {
        var matches = CommandMatches()
        val asked = mutableListOf<Pair<Command, DateSpan?>>()
        override suspend fun find(command: Command, dates: DateSpan?): CommandMatches {
            asked += command to dates
            return matches
        }

        override suspend fun close() = Unit
    }

    private fun found(id: Long, why: WhyFound = WhyFound.Name) = FoundFile(IndexedDoc(docFile(id), null), why)

    private val finder = FakeFinder()
    private val drafts = FileDraftPlans()
    private val executor = FakeFileActionExecutor()
    private val studyStart = StudyStart(ApplicationProvider.getApplicationContext<Context>())
    private val clock = Clock.fixed(Instant.parse("2026-12-25T10:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(text: String) = CommandViewModel(
        SavedStateHandle(mapOf(CommandViewModel.KEY_TEXT to text)), finder, drafts, studyStart, clock,
        CoroutineScope(UnconfinedTestDispatcher()),
        Renaming(executor, FakeStorageRoots(listOf(File("/storage/emulated/0"))), UnconfinedTestDispatcher()),
    )

    @Test
    fun aRefusedCommandLooksNothingUp() {
        val vm = viewModel("don't delete my notes")

        assertThat(vm.uiState.value.refusal).isEqualTo(Refusal.NEGATED)
        assertThat(finder.asked).isEmpty()
        assertThat(vm.startReview()).isNull()
    }

    @Test
    fun aChangeGoesToReviewAndNothingRunsBefore() {
        finder.matches = CommandMatches(files = listOf(found(1), found(2)), maybe = listOf(found(3, WhyFound.InText(4)), found(4, WhyFound.InText(1))))
        val vm = viewModel("archive my dbms notes")
        vm.toggle(2)
        vm.toggle(3)

        val plan = drafts.get(checkNotNull(vm.startReview()))!!

        assertThat(plan.asked).isEqualTo(ActionType.ARCHIVE)
        assertThat(plan.items.map { it.file.id to it.reason }).containsExactly(1L to ActionReason.ASKED_FOR, 3L to ActionReason.PICKED_BY_HAND)
        assertThat(plan.title).isEqualTo("dbms")
        assertThat(executor.lastPlan).isNull()
    }

    @Test
    fun filesOfSeveralSubjectsWaitForAChoice() {
        val shift = subject(1, "Water · Metal", "2026-01-01")
        val pump = subject(2, "Water · Pump", "2026-01-01")
        finder.matches = CommandMatches(listOf(found(1, WhyFound.InSubject(shift)), found(2, WhyFound.InSubject(pump))), subjects = listOf(shift, pump))
        val vm = viewModel("trash water notes")

        assertThat(vm.startReview()).isNull()
        vm.toggleSubject(2)

        assertThat(drafts.get(checkNotNull(vm.startReview()))!!.ids).containsExactly(2L)
    }

    @Test
    fun aSemesterAsksOnceWhenTheCourseBegan() {
        val vm = viewModel("archive semester 1")
        assertThat(vm.uiState.value.needsStudyStart).isTrue()
        assertThat(finder.asked).isEmpty()

        vm.setStudyStart(YearMonth.of(2024, 7))

        val firstSemester = DateSpan(LocalDate.of(2024, 7, 1), LocalDate.of(2025, 1, 1))
        assertThat(finder.asked.single().second).isEqualTo(firstSemester)
        viewModel("find slides from sem 1")
        assertThat(finder.asked.last().second).isEqualTo(firstSemester)
    }

    @Test
    fun aCorrectionThatLeavesEveryFileIsRefused() {
        finder.matches = CommandMatches(listOf(found(1)))
        val vm = viewModel("trash my dbms notes")

        vm.correct(vm.uiState.value.command!!.copy(topic = null))

        assertThat(vm.uiState.value.refusal).isEqualTo(Refusal.TOO_BROAD)
        assertThat(vm.startReview()).isNull()
    }

    @Test
    fun findingNeverGoesToReviewUntilTheActionIsChanged() {
        finder.matches = CommandMatches(listOf(found(1)))
        val vm = viewModel("dbms")
        assertThat(vm.startReview()).isNull()

        vm.correct(vm.uiState.value.command!!.copy(action = CommandAction.MOVE))

        val plan = drafts.get(checkNotNull(vm.startReview()))!!
        assertThat(plan.operation).isEqualTo(FileOperation.Move("Documents/dbms"))
    }

    @Test
    fun everyExampleDoesWhatItSays() {
        val examples = ApplicationProvider.getApplicationContext<Context>().resources.getStringArray(R.array.command_examples)

        val actions = examples.map { viewModel(it).uiState.value.command?.action }

        assertThat(actions).containsExactly(
            CommandAction.FIND, CommandAction.ARCHIVE, CommandAction.TRASH, CommandAction.RENAME,
            CommandAction.FIND, CommandAction.MOVE, CommandAction.TRASH, CommandAction.ARCHIVE,
        ).inOrder()
    }

    @Test
    fun everyHintFindsSomethingInParticular() {
        val hints = ApplicationProvider.getApplicationContext<Context>().resources.getStringArray(R.array.home_hints)

        hints.forEach { hint ->
            val command = viewModel(hint).uiState.value.command
            println("$hint -> $command")
            assertThat(command?.action).isEqualTo(CommandAction.FIND)
            assertThat(command?.isNarrowed).isTrue()
        }
    }
}
