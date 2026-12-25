package app.tidyfox.ui.photos.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.photos.PhotoSafetyViolation
import app.tidyfox.core.model.ActionReason
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.photos.common.ConsentEffect
import app.tidyfox.ui.photos.common.MediaTile

@Composable
fun PhotoReviewRoute(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: PhotoReviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val consent by viewModel.consent.collectAsStateWithLifecycle()
    ConsentEffect(consent, onLaunched = viewModel::onConsentLaunched, onResult = viewModel::onConsentResult)
    PhotoReviewScreen(
        state = state,
        onBack = onBack,
        onToggle = viewModel::toggle,
        onConfirm = viewModel::confirm,
        onConfirmLargeBatch = viewModel::confirmLargeBatch,
        onDismissLargeBatch = viewModel::dismissLargeBatch,
        onUndo = viewModel::undo,
        onDone = onDone,
    )
}

@Composable
fun PhotoReviewScreen(
    state: PhotoReviewUiState,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onConfirm: () -> Unit,
    onConfirmLargeBatch: () -> Unit,
    onDismissLargeBatch: () -> Unit,
    onUndo: () -> Unit,
    onDone: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.review_title), if (state is PhotoReviewUiState.Reviewing) onBack else onDone) },
        bottomBar = { if (state is PhotoReviewUiState.Reviewing) ConfirmBar(state, onConfirm) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state) {
                PhotoReviewUiState.Expired -> Outcome(
                    title = stringResource(R.string.review_expired_title),
                    body = stringResource(R.string.review_expired_body),
                    primary = stringResource(R.string.action_done) to onDone,
                )
                is PhotoReviewUiState.Reviewing -> PhotoReviewGrid(state, onToggle)
                is PhotoReviewUiState.Trashed -> Outcome(
                    title = pluralStringResource(R.plurals.trashed_title, state.result.succeeded, state.result.succeeded),
                    body = stringResource(R.string.trashed_body, fileSize(state.result.bytes)),
                    note = if (state.result.failed > 0) {
                        pluralStringResource(R.plurals.not_moved, state.result.failed, state.result.failed)
                    } else {
                        null
                    },
                    primary = stringResource(R.string.action_done) to onDone,
                    secondary = stringResource(R.string.action_undo) to onUndo,
                    busy = state.undoing,
                )
                is PhotoReviewUiState.Undone -> Outcome(
                    title = pluralStringResource(R.plurals.restored_title, state.result.succeeded, state.result.succeeded),
                    body = stringResource(R.string.restored_body),
                    primary = stringResource(R.string.action_done) to onDone,
                )
            }
        }
    }

    if (state is PhotoReviewUiState.Reviewing && state.askSecondConfirmation) {
        AlertDialog(
            onDismissRequest = onDismissLargeBatch,
            title = { Text(stringResource(R.string.large_batch_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.large_batch_body,
                        pluralStringResource(R.plurals.file_count, state.tickedCount, state.tickedCount),
                        fileSize(state.tickedBytes),
                    ),
                )
            },
            confirmButton = { TextButton(onClick = onConfirmLargeBatch) { Text(stringResource(R.string.large_batch_confirm)) } },
            dismissButton = { TextButton(onClick = onDismissLargeBatch) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun PhotoReviewGrid(state: PhotoReviewUiState.Reviewing, onToggle: (Long) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 112.dp),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "intro") {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.review_intro), style = MaterialTheme.typography.bodyMedium)
                if (state.refusal.isNotEmpty()) Problem(state.refusal.map { it.message() })
                if (state.failed) Problem(listOf(stringResource(R.string.review_failed)))
            }
        }
        items(state.items, key = { it.item.id }) { planned ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MediaTile(
                    item = planned.item,
                    selected = planned.item.id in state.ticked,
                    onToggle = { onToggle(planned.item.id) },
                )
                Text(
                    text = planned.reason.label(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(fileSize(planned.item.sizeBytes), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ConfirmBar(state: PhotoReviewUiState.Reviewing, onConfirm: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(R.plurals.review_ticked_of, state.items.size, state.tickedCount, state.items.size),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    fileSize(state.tickedBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(32.dp))
            } else {
                Button(onClick = onConfirm, enabled = state.tickedCount > 0) {
                    Text(stringResource(R.string.action_move_to_trash))
                }
            }
        }
    }
}

@Composable
private fun Problem(lines: List<String>) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
}

@Composable
private fun Outcome(
    title: String,
    body: String,
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
    note: String? = null,
    busy: Boolean = false,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (note != null) {
            Spacer(Modifier.height(8.dp))
            Text(note, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(32.dp))
            } else {
                secondary?.let { (label, action) -> OutlinedButton(onClick = action) { Text(label) } }
                Button(onClick = primary.second) { Text(primary.first) }
            }
        }
    }
}

@Composable
private fun ActionReason.label(): String = when (this) {
    ActionReason.PICKED_BY_HAND, ActionReason.COPY, ActionReason.OLD_SUBJECT, ActionReason.KEEP_DATE_PASSED, ActionReason.ASKED_FOR ->
        stringResource(R.string.reason_picked_by_hand)
}

@Composable
private fun PhotoSafetyViolation.message(): String = when (this) {
    PhotoSafetyViolation.EmptyPlan -> stringResource(R.string.violation_empty)
    is PhotoSafetyViolation.DuplicateEntries -> stringResource(R.string.violation_duplicates)
    is PhotoSafetyViolation.FavoriteNotPickedByHand -> stringResource(R.string.violation_favorites)
    is PhotoSafetyViolation.AlreadyTrashed -> stringResource(R.string.violation_already_trashed)
    is PhotoSafetyViolation.WouldRemoveEveryCopy -> stringResource(R.string.violation_every_copy)
}
