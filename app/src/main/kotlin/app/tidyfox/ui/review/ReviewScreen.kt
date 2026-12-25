package app.tidyfox.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel

@Composable
fun ReviewRoute(onBack: () -> Unit, onDone: () -> Unit, viewModel: ReviewViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ReviewScreen(
        state = state,
        onBack = onBack,
        onDone = onDone,
        onToggle = viewModel::toggle,
        onOperation = viewModel::setOperation,
        onZipName = viewModel::setZipName,
        onFolder = viewModel::setFolder,
        onConfirm = { viewModel.confirm() },
        onConfirmAgain = { viewModel.confirm(secondConfirmationGiven = true) },
        onDismissSecond = viewModel::dismissSecondConfirmation,
        onUndo = viewModel::undo,
    )
}

@Composable
fun ReviewScreen(
    state: ReviewUiState,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onToggle: (Long) -> Unit,
    onOperation: (ReviewOperation) -> Unit,
    onZipName: (String) -> Unit,
    onConfirm: () -> Unit,
    onConfirmAgain: () -> Unit,
    onDismissSecond: () -> Unit,
    onUndo: () -> Unit,
    onFolder: (String) -> Unit = {},
) {
    when (state) {
        ReviewUiState.Expired -> Outcome(
            title = stringResource(R.string.review_expired_title),
            body = stringResource(R.string.review_expired_body),
            onDone = onBack,
        )
        is ReviewUiState.Reviewing -> Reviewing(state, onBack, onToggle, onOperation, onZipName, onFolder, onConfirm, onConfirmAgain, onDismissSecond)
        is ReviewUiState.Done -> Outcome(
            title = doneTitle(state.result),
            body = doneBody(state.result),
            onDone = onDone,
            onUndo = if (state.result.succeeded > 0) onUndo else null,
            undoing = state.undoing,
        )
        is ReviewUiState.Undone -> Outcome(
            title = pluralStringResource(R.plurals.review_undone_title, state.result.succeeded, state.result.succeeded),
            body = if (state.result.failed > 0) {
                pluralStringResource(R.plurals.review_not_put_back, state.result.failed, state.result.failed)
            } else {
                stringResource(R.string.review_undone_body)
            },
            onDone = onDone,
        )
    }
}

@Composable
private fun Reviewing(
    state: ReviewUiState.Reviewing,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onOperation: (ReviewOperation) -> Unit,
    onZipName: (String) -> Unit,
    onFolder: (String) -> Unit,
    onConfirm: () -> Unit,
    onConfirmAgain: () -> Unit,
    onDismissSecond: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.review_title), onBack) },
        bottomBar = { ConfirmBar(state, onConfirm) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { OperationChoice(state, onOperation, onZipName, onFolder) }
            if (state.refusal.isNotEmpty()) {
                item {
                    Card(
                        Modifier.fillMaxWidth().padding(16.dp).testTag("refusal"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            state.refusal.forEach { Text(violationText(it), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            items(state.items, key = { it.id }) { file ->
                FileRow(
                    file = file,
                    detail = stringResource(R.string.review_reason_line, reasonLabel(state.reasons[file.id]), folderLabel(file.folder)),
                    checked = file.id in state.ticked,
                    onCheckedChange = { onToggle(file.id) },
                )
            }
        }
    }
    state.secondConfirmation?.let { second ->
        AlertDialog(
            onDismissRequest = onDismissSecond,
            title = { Text(stringResource(R.string.review_second_title)) },
            text = {
                Text(pluralStringResource(R.plurals.review_second_body, second.fileCount, second.fileCount, fileSize(second.totalBytes)))
            },
            confirmButton = { TextButton(onClick = onConfirmAgain) { Text(stringResource(R.string.review_second_confirm)) } },
            dismissButton = { TextButton(onClick = onDismissSecond) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun OperationChoice(state: ReviewUiState.Reviewing, onOperation: (ReviewOperation) -> Unit, onZipName: (String) -> Unit, onFolder: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.choices.size > 1) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            state.choices.forEachIndexed { i, op ->
                SegmentedButton(
                    selected = state.operation == op,
                    onClick = { onOperation(op) },
                    shape = SegmentedButtonDefaults.itemShape(i, state.choices.size),
                    enabled = !state.busy,
                ) {
                    Text(stringResource(if (op == ReviewOperation.ARCHIVE) R.string.review_archive else R.string.review_trash))
                }
            }
        }
        when (state.operation) {
            ReviewOperation.ARCHIVE -> {
                OutlinedTextField(
                    value = state.zipName,
                    onValueChange = onZipName,
                    label = { Text(stringResource(R.string.review_zip_name)) },
                    suffix = { Text(".zip") },
                    singleLine = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().testTag("zipName"),
                )
                Text(stringResource(R.string.review_archive_explain, state.zipFolder), style = MaterialTheme.typography.bodyMedium)
            }
            ReviewOperation.TRASH -> Text(stringResource(R.string.review_trash_explain), style = MaterialTheme.typography.bodyMedium)
            ReviewOperation.MOVE -> {
                OutlinedTextField(
                    value = state.toFolder.orEmpty(),
                    onValueChange = onFolder,
                    label = { Text(stringResource(R.string.review_move_folder)) },
                    singleLine = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().testTag("toFolder"),
                )
                Text(stringResource(R.string.review_move_explain), style = MaterialTheme.typography.bodyMedium)
                if (state.movesChatFiles) {
                    Text(stringResource(R.string.review_move_chat), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ConfirmBar(state: ReviewUiState.Reviewing, onConfirm: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                pluralStringResource(R.plurals.review_ticked_of_size, state.items.size, state.ticked.size, state.items.size, fileSize(state.tickedBytes)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onConfirm, enabled = state.canConfirm, modifier = Modifier.testTag("confirm")) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                } else {
                    val n = state.ticked.size
                    Text(
                        when (state.operation) {
                            ReviewOperation.ARCHIVE -> pluralStringResource(R.plurals.review_confirm_archive, n, n)
                            ReviewOperation.TRASH -> pluralStringResource(R.plurals.review_confirm_trash, n, n)
                            ReviewOperation.MOVE -> pluralStringResource(R.plurals.review_confirm_move, n, n)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun reasonLabel(reason: ActionReason?): String = stringResource(
    when (reason) {
        ActionReason.COPY -> R.string.reason_copy
        ActionReason.ASKED_FOR -> R.string.reason_asked_for
        ActionReason.OLD_SUBJECT -> R.string.reason_old_subject
        ActionReason.KEEP_DATE_PASSED -> R.string.reason_keep_date_passed
        ActionReason.PICKED_BY_HAND, null -> R.string.reason_picked_by_hand
    },
)

@Composable
private fun doneTitle(result: FileBatchResult): String = when (result.type) {
    ActionType.ARCHIVE -> pluralStringResource(R.plurals.review_archived_title, result.succeeded, result.succeeded)
    ActionType.MOVE -> pluralStringResource(R.plurals.review_moved_title, result.succeeded, result.succeeded)
    else -> pluralStringResource(R.plurals.review_trashed_title, result.succeeded, result.succeeded)
}

@Composable
private fun doneBody(result: FileBatchResult): String {
    val main = when (result.type) {
        ActionType.ARCHIVE -> stringResource(R.string.review_archived_body)
        ActionType.MOVE -> stringResource(R.string.review_moved_body)
        else -> stringResource(R.string.review_trashed_body)
    }
    return if (result.failed > 0) {
        main + "\n\n" + pluralStringResource(R.plurals.review_not_moved, result.failed, result.failed)
    } else {
        main
    }
}

@Composable
private fun Outcome(title: String, body: String, onDone: () -> Unit, onUndo: (() -> Unit)? = null, undoing: Boolean = false) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                Text(body, style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (onUndo != null) {
                        OutlinedButton(onClick = onUndo, enabled = !undoing) { Text(stringResource(R.string.action_undo)) }
                    }
                    Button(onClick = onDone, enabled = !undoing) { Text(stringResource(R.string.action_done)) }
                }
            }
        }
    }
}
