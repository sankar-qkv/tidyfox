package app.tidyfox.ui.review

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.DuskTitle
import app.tidyfox.ui.dusk.MAX_PILE
import app.tidyfox.ui.dusk.PILE_HEIGHT
import app.tidyfox.ui.dusk.PaperField
import app.tidyfox.ui.dusk.Papers
import app.tidyfox.ui.dusk.PileStep
import app.tidyfox.ui.dusk.SheetEdge
import app.tidyfox.ui.dusk.WideButton
import app.tidyfox.ui.dusk.duskBackground
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme
import kotlin.math.min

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
            tidied = state.result.succeeded,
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
    val ticked = state.ticked.size
    DuskSheetScreen(
        title = when (state.operation) {
            ReviewOperation.ARCHIVE -> pluralStringResource(R.plurals.files_to_archive, ticked, ticked)
            ReviewOperation.TRASH -> pluralStringResource(R.plurals.files_to_trash, ticked, ticked)
            ReviewOperation.MOVE -> pluralStringResource(R.plurals.files_to_move, ticked, ticked)
        },
        onBack = onBack,
        note = pluralStringResource(R.plurals.review_ticked_of_size, state.items.size, ticked, state.items.size, fileSize(state.tickedBytes)),
        papers = Papers.Row(ticked),
        bottomBar = { ConfirmButton(state, onConfirm) },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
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
                    detail = reviewLine(file, state.reasons[file.id]),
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
    Column(Modifier.fillMaxWidth().padding(start = SheetEdge, end = SheetEdge, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                Text(stringResource(R.string.review_archive_explain, state.zipFolder), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ReviewOperation.TRASH -> Text(stringResource(R.string.review_trash_explain), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ReviewOperation.MOVE -> {
                OutlinedTextField(
                    value = state.toFolder.orEmpty(),
                    onValueChange = onFolder,
                    label = { Text(stringResource(R.string.review_move_folder)) },
                    singleLine = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().testTag("toFolder"),
                )
                Text(stringResource(R.string.review_move_explain), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.movesChatFiles) {
                    Text(stringResource(R.string.review_move_chat), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ConfirmButton(state: ReviewUiState.Reviewing, onConfirm: () -> Unit) {
    WideButton(onConfirm, Modifier.testTag("confirm"), enabled = state.canConfirm) {
        if (state.busy) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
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

/** The folder, after the reason when it is not simply that the user asked for the file. */
@Composable
private fun reviewLine(file: FileItem, reason: ActionReason?): String {
    val folder = folderLabel(file.folder)
    val asked = reason == null || reason == ActionReason.ASKED_FOR || reason == ActionReason.PICKED_BY_HAND
    return if (asked) folder else stringResource(R.string.list_two, reasonLabel(reason), folder)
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

/** How it went. The sheets of [tidied] files stack up, and the stack turns into the fox. */
@Composable
private fun Outcome(title: String, body: String, onDone: () -> Unit, onUndo: (() -> Unit)? = null, undoing: Boolean = false, tidied: Int = 0) = OnDuskTheme {
    MatchNavigationBar()
    BoxWithConstraints(Modifier.fillMaxSize().duskBackground()) {
        val height = maxHeight
        val stacked = tidied > 0 && height >= 600.dp
        PaperField(if (stacked) Papers.Pile(tidied) else Papers.Loose(0.45f), Modifier.fillMaxSize(), start = Papers.Row(tidied))
        if (stacked) StackedFox(tidied, top = height * PILE_HEIGHT)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.padding(top = height * if (stacked) 0.44f else 0.3f, bottom = 24.dp, start = 12.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                DuskTitle(title)
                Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WideButton(onDone, enabled = !undoing) { Text(stringResource(R.string.action_done)) }
                if (onUndo != null) {
                    WideButton(onUndo, enabled = !undoing, colors = ButtonDefaults.filledTonalButtonColors()) { Text(stringResource(R.string.action_undo)) }
                }
            }
        }
    }
}

/** Lands on the top sheet of the pile once the sheets are there. */
@Composable
private fun BoxScope.StackedFox(sheets: Int, top: Dp) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(durationMillis = 450, delayMillis = 850)) }
    Image(
        painterResource(R.drawable.ic_fox),
        contentDescription = null,
        Modifier
            .align(Alignment.TopCenter)
            .offset(y = top - PileStep * (min(sheets, MAX_PILE) - 1) - FoxHeight * 0.6f)
            .size(FoxHeight * 42 / 62, FoxHeight)
            .graphicsLayer {
                alpha = shown.value
                scaleX = 0.82f + 0.18f * shown.value
                scaleY = scaleX
            },
    )
}

private val FoxHeight = 126.dp
