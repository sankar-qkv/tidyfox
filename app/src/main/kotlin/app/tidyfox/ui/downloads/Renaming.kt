package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.ActionOutcome
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.FileSafetyViolation
import app.tidyfox.analyzers.names.NameAdvisor
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.model.file.DownloadFolders
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.ui.review.violationText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class RenameUiState(
    val target: Target? = null,
    val message: Message? = null,
) {
    /** The open dialog. [name] is offered without its extension, which stays as it is. */
    data class Target(
        val file: FileItem,
        val name: String,
        /** A chat finds its files by name, so one of those is moved to Documents rather than renamed in place. */
        val toDocuments: Boolean,
        val busy: Boolean = false,
        val refusal: List<FileSafetyViolation> = emptyList(),
    )

    sealed interface Message {
        data class Renamed(val name: String, val batchId: String, val moved: Boolean) : Message
        data object Failed : Message
        data class Undone(val worked: Boolean) : Message
    }
}

/** Renames one file after the user confirms its new name, and undoes it. */
class Renaming @Inject constructor(
    private val executor: FileActionExecutor,
    private val roots: StorageRoots,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val _state = MutableStateFlow(RenameUiState())
    val state: StateFlow<RenameUiState> = _state.asStateFlow()

    /** Opens the dialog with [suggestion], or with the name the file has. */
    fun start(scope: CoroutineScope, file: FileItem, suggestion: String?) {
        val toDocuments = DownloadFolders.isChatApp(file.folder)
        scope.launch {
            val folder = if (toDocuments) documentsFor(file) else File(file.path).parentFile
            val name = withContext(ioDispatcher) {
                NameAdvisor.freeName(suggestion ?: file.name) { it != file.name && File(folder, it).exists() }
            }
            _state.value = RenameUiState(RenameUiState.Target(file, name.removeSuffix(suffixOf(file)), toDocuments))
        }
    }

    fun dismiss() {
        if (_state.value.target?.busy != true) _state.value = RenameUiState()
    }

    fun confirm(scope: CoroutineScope, name: String) {
        val target = _state.value.target?.takeIf { !it.busy } ?: return
        val file = target.file
        val fullName = name.trim() + suffixOf(file)
        if (fullName == file.name && !target.toDocuments) return dismiss()
        val names = mapOf(file.id to fullName)
        val operation = if (target.toDocuments) FileOperation.Move(documentsFor(file).path, names) else FileOperation.Rename(names)
        _state.value = RenameUiState(target.copy(busy = true, refusal = emptyList()))
        scope.launch {
            _state.value = when (val outcome = executor.execute(FilePlan.pickedByHand(operation, listOf(file)), secondConfirmationGiven = true)) {
                is ActionOutcome.Refused -> RenameUiState(target.copy(name = name, refusal = outcome.violations))
                is ActionOutcome.Done if outcome.result.succeeded > 0 ->
                    RenameUiState(message = RenameUiState.Message.Renamed(fullName, outcome.result.batchId, target.toDocuments))
                else -> RenameUiState(message = RenameUiState.Message.Failed)
            }
        }
    }

    fun undo(scope: CoroutineScope, batchId: String) {
        scope.launch {
            _state.value = RenameUiState(message = RenameUiState.Message.Undone(executor.undo(batchId).succeeded > 0))
        }
    }

    fun messageShown() {
        _state.value = _state.value.copy(message = null)
    }

    private fun documentsFor(file: FileItem) = File(checkNotNull(roots.volumeOf(file.path)) { "Not on a storage volume" }, "Documents")

    private fun suffixOf(file: FileItem): String = if (file.ext.isEmpty()) "" else file.name.takeLast(file.ext.length + 1)
}

/** The rename dialog, and the message with its undo, for any screen that renames. */
@Composable
fun RenameHost(renaming: Renaming, scope: CoroutineScope, snackbar: SnackbarHostState) {
    val state by renaming.state.collectAsStateWithLifecycle()
    state.target?.let { RenameDialog(it, renaming::dismiss) { name -> renaming.confirm(scope, name) } }

    val message = state.message
    val text = when (message) {
        is RenameUiState.Message.Renamed -> stringResource(if (message.moved) R.string.rename_moved else R.string.rename_done, message.name)
        RenameUiState.Message.Failed -> stringResource(R.string.rename_failed)
        is RenameUiState.Message.Undone -> stringResource(if (message.worked) R.string.rename_undone else R.string.rename_undo_failed)
        null -> null
    }
    val undo = stringResource(R.string.action_undo)
    LaunchedEffect(message) {
        if (text == null) return@LaunchedEffect
        val batch = (message as? RenameUiState.Message.Renamed)?.batchId
        val result = snackbar.showSnackbar(text, actionLabel = if (batch == null) null else undo, withDismissAction = batch != null)
        renaming.messageShown()
        if (batch != null && result == SnackbarResult.ActionPerformed) renaming.undo(scope, batch)
    }
}

@Composable
fun RenameDialog(target: RenameUiState.Target, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable(target.file.id) { mutableStateOf(target.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (target.toDocuments) R.string.rename_move_title else R.string.rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rename_now, target.file.name), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    suffix = { if (target.file.ext.isNotEmpty()) Text(".${target.file.ext}") },
                    enabled = !target.busy,
                    singleLine = true,
                    modifier = Modifier.testTag("newName"),
                )
                Text(
                    stringResource(if (target.toDocuments) R.string.rename_chat_explain else R.string.rename_explain),
                    style = MaterialTheme.typography.bodySmall,
                )
                target.refusal.forEach { Text(violationText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank() && !target.busy) {
                Text(stringResource(if (target.toDocuments) R.string.rename_move_confirm else R.string.rename_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !target.busy) { Text(stringResource(R.string.action_cancel)) } },
    )
}
