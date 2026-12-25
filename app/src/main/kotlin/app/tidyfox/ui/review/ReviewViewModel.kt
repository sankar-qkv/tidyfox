package app.tidyfox.ui.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tidyfox.actions.ActionOutcome
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.FileSafetyViolation
import app.tidyfox.analyzers.command.Folders
import app.tidyfox.analyzers.names.NameAdvisor
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.file.DownloadFolders
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.scanner.work.FileScanScheduler
import app.tidyfox.ui.downloads.today
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What review can do with the ticked files. Archive comes first: old notes are often worth keeping. A move is only offered when asked for. */
enum class ReviewOperation { ARCHIVE, TRASH, MOVE }

sealed interface ReviewUiState {
    /** The draft is gone (Android ended the app); nothing was changed. */
    data object Expired : ReviewUiState

    data class Reviewing(
        val items: List<FileItem>,
        val reasons: Map<Long, ActionReason>,
        val ticked: Set<Long>,
        val operation: ReviewOperation,
        val zipName: String,
        /** Where the zip goes, shown under the name: "Archive" on main storage. */
        val zipFolder: String,
        /** Where a move puts the files, such as "Documents/Physics"; null when no move was asked for. */
        val toFolder: String? = null,
        val busy: Boolean = false,
        val secondConfirmation: SecondConfirmation? = null,
        val refusal: List<FileSafetyViolation> = emptyList(),
    ) : ReviewUiState {
        val tickedItems: List<FileItem> get() = items.filter { it.id in ticked }
        val tickedBytes: Long get() = tickedItems.sumOf { it.sizeBytes }
        val choices: List<ReviewOperation> get() = if (toFolder == null) listOf(ReviewOperation.ARCHIVE, ReviewOperation.TRASH) else listOf(ReviewOperation.MOVE)
        val canConfirm: Boolean
            get() = ticked.isNotEmpty() && !busy && when (operation) {
                ReviewOperation.TRASH -> true
                ReviewOperation.ARCHIVE -> zipName.isNotBlank()
                ReviewOperation.MOVE -> toFolder?.let(Folders::read) != null
            }

        /** A chat finds its files by place and name, so it loses the ones that move. */
        val movesChatFiles: Boolean get() = operation == ReviewOperation.MOVE && tickedItems.any { DownloadFolders.isChatApp(it.folder) }
    }

    data class SecondConfirmation(val fileCount: Int, val totalBytes: Long)

    data class Done(val result: FileBatchResult, val undoing: Boolean = false) : ReviewUiState

    data class Undone(val result: FileBatchResult) : ReviewUiState
}

/**
 * Shows every file of a draft plan with its reason and size, lets the user
 * untick any, choose archive or trash, and confirm once. The executor checks
 * the safety rules again before anything moves.
 */
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    drafts: FileDraftPlans,
    private val executor: FileActionExecutor,
    private val roots: StorageRoots,
    private val scanScheduler: FileScanScheduler,
    clock: Clock,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val draft: FilePlan? = savedState.get<String>(KEY_PLAN_ID)?.let(drafts::get)
    private val archiveFolder: File? = roots.volumes().firstOrNull()?.let { File(it, ARCHIVE_FOLDER) }

    private val _uiState = MutableStateFlow(initialState(clock.today()))
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    private fun initialState(today: LocalDate): ReviewUiState {
        val plan = draft ?: return ReviewUiState.Expired
        val ticked = savedState.get<LongArray>(KEY_TICKED)?.toSet() ?: plan.ids
        val operation = savedState.get<String>(KEY_OPERATION)?.let(ReviewOperation::valueOf) ?: suggestedOperation(plan)
        val zipName = savedState.get<String>(KEY_ZIP) ?: freeZipName(plan.title?.let(::asFileName) ?: "Tidyfox $today")
        val toFolder = savedState.get<String>(KEY_FOLDER) ?: (plan.operation as? FileOperation.Move)?.toFolder
        return ReviewUiState.Reviewing(plan.items.map { it.file }, plan.items.associate { it.file.id to it.reason }, ticked, operation, zipName, ARCHIVE_FOLDER, toFolder)
    }

    /** Another file still holds a copy's text, or the user said they would be done with it: nothing to keep in a zip. */
    private fun suggestedOperation(plan: FilePlan): ReviewOperation = when {
        plan.operation is FileOperation.Move -> ReviewOperation.MOVE
        plan.asked == ActionType.TRASH -> ReviewOperation.TRASH
        plan.asked == ActionType.ARCHIVE -> ReviewOperation.ARCHIVE
        plan.items.all { it.reason == ActionReason.COPY || it.reason == ActionReason.KEEP_DATE_PASSED } -> ReviewOperation.TRASH
        else -> ReviewOperation.ARCHIVE
    }

    /** A subject's name without the characters a file name cannot have. */
    private fun asFileName(title: String): String? =
        title.replace(Regex("""[\\/:*?"<>|·\s]+"""), " ").trim().trimStart('.').take(MAX_ZIP_NAME).trim().ifEmpty { null }

    fun toggle(id: Long) = updateReviewing {
        val ticked = if (id in it.ticked) it.ticked - id else it.ticked + id
        savedState[KEY_TICKED] = ticked.toLongArray()
        it.copy(ticked = ticked, refusal = emptyList())
    }

    fun setOperation(operation: ReviewOperation) = updateReviewing {
        savedState[KEY_OPERATION] = operation.name
        it.copy(operation = operation, refusal = emptyList())
    }

    fun setZipName(name: String) = updateReviewing {
        savedState[KEY_ZIP] = name
        it.copy(zipName = name, refusal = emptyList())
    }

    fun setFolder(folder: String) = updateReviewing {
        savedState[KEY_FOLDER] = folder
        it.copy(toFolder = folder, refusal = emptyList())
    }

    fun dismissSecondConfirmation() = updateReviewing { it.copy(secondConfirmation = null) }

    fun confirm(secondConfirmationGiven: Boolean = false) {
        val state = _uiState.value as? ReviewUiState.Reviewing ?: return
        val base = draft ?: return
        if (!state.canConfirm) return
        _uiState.value = state.copy(busy = true, secondConfirmation = null, refusal = emptyList())
        viewModelScope.launch {
            val ticked = base.only(state.ticked)
            val plan = when (state.operation) {
                ReviewOperation.TRASH -> ticked.copy(operation = FileOperation.Trash)
                ReviewOperation.ARCHIVE -> ticked.copy(operation = FileOperation.Archive(zipPath(state.zipName)))
                ReviewOperation.MOVE -> moveTo(ticked, checkNotNull(state.toFolder?.let(Folders::read)))
            }
            _uiState.value = when (val outcome = executor.execute(plan, secondConfirmationGiven)) {
                is ActionOutcome.Refused -> state.copy(busy = false, refusal = outcome.violations)
                is ActionOutcome.NeedsSecondConfirmation ->
                    state.copy(busy = false, secondConfirmation = ReviewUiState.SecondConfirmation(outcome.fileCount, outcome.totalBytes))
                is ActionOutcome.Done -> {
                    scanScheduler.scanNow()
                    ReviewUiState.Done(outcome.result)
                }
            }
        }
    }

    fun undo() {
        val done = _uiState.value as? ReviewUiState.Done ?: return
        if (done.undoing) return
        _uiState.value = done.copy(undoing = true)
        viewModelScope.launch {
            val result = executor.undo(done.result.batchId)
            scanScheduler.scanNow()
            _uiState.value = ReviewUiState.Undone(result)
        }
    }

    private fun zipPath(name: String): String {
        val trimmed = name.trim()
        val fileName = if (trimmed.endsWith(".zip", ignoreCase = true)) trimmed else "$trimmed.zip"
        return File(checkNotNull(archiveFolder) { "No storage volume" }, fileName).path
    }

    /**
     * Files already in the folder stay out of the plan, and a file whose name
     * is taken there, or by another file of the plan, gets "name (2)".
     */
    private suspend fun moveTo(plan: FilePlan, relativeFolder: String): FilePlan = withContext(ioDispatcher) {
        val folder = File(checkNotNull(roots.volumes().firstOrNull()) { "No storage volume" }, relativeFolder)
        val moving = plan.items.filterNot { File(it.file.path).parentFile?.path.equals(folder.path, ignoreCase = true) }
        // Compared without case, as Android's shared storage does.
        val taken = folder.list().orEmpty().mapTo(HashSet()) { it.lowercase() }
        val names = moving.associate { (file) ->
            file.id to NameAdvisor.freeName(file.name) { it.lowercase() in taken }.also { taken += it.lowercase() }
        }
        plan.copy(operation = FileOperation.Move(folder.path, names), items = moving)
    }

    /** "Tidyfox 2026-12-21", or "... (2)" when that zip already exists; never a name that would be refused. */
    private fun freeZipName(base: String): String = generateSequence(1) { it + 1 }
        .map { n -> if (n == 1) base else "$base ($n)" }
        .first { archiveFolder == null || !File(archiveFolder, "$it.zip").exists() }

    private inline fun updateReviewing(change: (ReviewUiState.Reviewing) -> ReviewUiState.Reviewing) {
        _uiState.update { state -> if (state is ReviewUiState.Reviewing && !state.busy) change(state) else state }
    }

    internal companion object {
        const val KEY_PLAN_ID = "planId"
        const val ARCHIVE_FOLDER = "Archive"
        private const val MAX_ZIP_NAME = 60
        private const val KEY_TICKED = "ticked"
        private const val KEY_OPERATION = "operation"
        private const val KEY_ZIP = "zip_name"
        private const val KEY_FOLDER = "to_folder"
    }
}
