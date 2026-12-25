package app.tidyfox.ui.command

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileKeepGroup
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.PlannedFile
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.CommandReader
import app.tidyfox.analyzers.command.CommandReading
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.analyzers.command.Folders
import app.tidyfox.analyzers.command.Refusal
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.index.CommandFinder
import app.tidyfox.index.CommandMatches
import app.tidyfox.index.FoundFile
import app.tidyfox.index.WhyFound
import app.tidyfox.ui.downloads.Renaming
import app.tidyfox.ui.downloads.suggestedName
import app.tidyfox.ui.downloads.today
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CommandUiState(
    /** What the user asked for, after any corrections; null before the first command and when it was refused. */
    val command: Command? = null,
    val refusal: Refusal? = null,
    /** The days [command] covers, with its semester worked out. */
    val dates: DateSpan? = null,
    val matches: CommandMatches = CommandMatches(),
    /** Files of a change that will go to review. */
    val ticked: Set<Long> = emptySet(),
    /** Which of several subjects are meant; until the user says, their files stay out. */
    val chosenSubjects: Set<Long> = emptySet(),
    val needsStudyStart: Boolean = false,
    val isLooking: Boolean = false,
    val failed: Boolean = false,
) {
    val changesFiles: Boolean get() = command?.action?.changesFiles == true
    val asksWhichSubject: Boolean get() = changesFiles && matches.subjects.size > 1

    /** The files that fit, without those of subjects the user has not chosen. */
    val files: List<FoundFile>
        get() = if (!asksWhichSubject) matches.files else matches.files.filter { (it.why as? WhyFound.InSubject)?.subject?.id?.let(chosenSubjects::contains) ?: true }

    val tickedFiles: List<FoundFile> get() = (files + matches.maybe).filter { it.file.id in ticked }
}

/** Reads a typed command, shows what it was read as and which files it means, and hands those to review. */
@HiltViewModel
class CommandViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val finder: CommandFinder,
    private val drafts: FileDraftPlans,
    private val studyStart: StudyStart,
    private val clock: Clock,
    @ApplicationScope private val appScope: CoroutineScope,
    val renaming: Renaming,
) : ViewModel() {

    val text: StateFlow<String> = savedState.getStateFlow(KEY_TEXT, "")

    private val _uiState = MutableStateFlow(CommandUiState())
    val uiState: StateFlow<CommandUiState> = _uiState.asStateFlow()
    private var looking: Job? = null

    init {
        if (text.value.isNotBlank()) submit()
    }

    fun onTextChange(text: String) {
        savedState[KEY_TEXT] = text
    }

    fun submit(typed: String = text.value) {
        savedState[KEY_TEXT] = typed
        looking?.cancel()
        when (val reading = CommandReader(clock.today()).read(typed)) {
            null -> _uiState.value = CommandUiState()
            is CommandReading.Refused -> _uiState.value = CommandUiState(refusal = reading.why)
            is CommandReading.Understood -> look(reading.command)
        }
    }

    /** The user corrected what was understood. A change that no longer says which files is not carried out. */
    fun correct(command: Command) {
        if (command.action.changesFiles && command.action != CommandAction.RENAME && !command.isNarrowed) {
            looking?.cancel()
            _uiState.value = CommandUiState(refusal = Refusal.TOO_BROAD)
        } else {
            look(command)
        }
    }

    fun setStudyStart(month: YearMonth) {
        studyStart.month = month
        _uiState.value.command?.let(::look)
    }

    /** Back to the question of when the studies began. */
    fun askStudyStart() = _uiState.update { it.copy(needsStudyStart = true) }

    private fun look(command: Command) {
        looking?.cancel()
        val start = studyStart.month
        if (command.period != null && start == null) {
            _uiState.value = CommandUiState(command, needsStudyStart = true)
            return
        }
        val semester = command.period?.let { it.datesFrom(checkNotNull(start), clock.today()) ?: NO_DAYS }
        val dates = listOfNotNull(command.dates, semester).reduceOrNull(DateSpan::and)
        _uiState.value = CommandUiState(command, dates = dates, isLooking = true)
        looking = viewModelScope.launch {
            _uiState.value = try {
                val matches = finder.find(command, dates).let { if (command.action == CommandAction.RENAME) forRenaming(command, it) else it }
                val ticked = if (command.action.changesFiles) matches.files.mapTo(LinkedHashSet()) { it.file.id } else emptySet()
                CommandUiState(command, dates = dates, matches = matches, ticked = ticked)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                CommandUiState(command, dates = dates, failed = true)
            }
        }
    }

    /** "Better names for my PDFs" is about the files that need one; a file asked for by topic is listed anyway. */
    private fun forRenaming(command: Command, matches: CommandMatches): CommandMatches =
        if (command.topic != null) matches else matches.copy(files = matches.files.filter { it.item.suggestedName() != null })

    fun toggle(id: Long) = _uiState.update { it.copy(ticked = if (id in it.ticked) it.ticked - id else it.ticked + id) }

    fun toggleSubject(id: Long) = _uiState.update {
        it.copy(chosenSubjects = if (id in it.chosenSubjects) it.chosenSubjects - id else it.chosenSubjects + id)
    }

    fun rename(found: FoundFile) = renaming.start(viewModelScope, found.file, _uiState.value.command?.newName?.let { withExtension(it, found) } ?: found.item.suggestedName())

    private fun withExtension(name: String, found: FoundFile) = if (found.file.ext.isEmpty()) name else "$name.${found.file.ext}"

    /** Hands the ticked files to review; returns the draft's id, or null when there is nothing to review. */
    fun startReview(): String? {
        val state = _uiState.value
        val command = state.command ?: return null
        val picked = state.tickedFiles
        val asked = when (command.action) {
            CommandAction.ARCHIVE -> ActionType.ARCHIVE
            CommandAction.TRASH -> ActionType.TRASH
            CommandAction.MOVE -> ActionType.MOVE
            CommandAction.FIND, CommandAction.RENAME -> return null
        }
        if (picked.isEmpty()) return null
        val offered = state.matches.maybe.mapTo(HashSet()) { it.file.id }
        val folder = command.toFolder ?: Folders.read(command.topic?.let { "Documents/${it.replace('/', ' ')}" } ?: "Documents/Sorted")
        return drafts.put(
            FilePlan(
                // Review makes the final operation, once the zip or folder is settled.
                operation = if (asked == ActionType.MOVE) FileOperation.Move(checkNotNull(folder)) else FileOperation.Trash,
                items = picked.map { found ->
                    val added = found.file.id in offered
                    val reason = if (added) ActionReason.PICKED_BY_HAND else if (command.copiesOnly) ActionReason.COPY else ActionReason.ASKED_FOR
                    PlannedFile(found.file, reason, pickedByHand = added)
                },
                keepGroups = state.matches.keepSets.map(::FileKeepGroup),
                title = command.topic,
                asked = asked,
            ),
        )
    }

    override fun onCleared() {
        appScope.launch { finder.close() }
    }

    internal companion object {
        const val KEY_TEXT = "text"

        /** For a semester before the first: no file fits. */
        private val NO_DAYS = DateSpan(LocalDate.MAX, LocalDate.MIN)
    }
}
