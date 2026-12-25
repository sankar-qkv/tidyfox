package app.tidyfox.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.FileBatch
import app.tidyfox.core.model.ActionType
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import java.io.File
import java.time.Duration
import java.time.Instant

@Composable
fun TrashRoute(onBack: () -> Unit, viewModel: TrashViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TrashScreen(state, onBack, viewModel::undo, viewModel::messageShown)
}

@Composable
fun TrashScreen(state: TrashUiState, onBack: () -> Unit, onUndo: (String) -> Unit, onMessageShown: () -> Unit) {
    val snackbar = remember { SnackbarHostState() }
    val message = state.lastUndo?.let { pluralStringResource(R.plurals.review_undone_title, it.succeeded, it.succeeded) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.showSnackbar(message)
            onMessageShown()
        }
    }
    DuskSheetScreen(stringResource(R.string.history_title), onBack, snackbar = { SnackbarHost(snackbar) }) {
        when {
            state.loading -> Unit
            state.batches.isEmpty() -> EmptyNote(stringResource(R.string.history_empty))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
                items(state.batches, key = { it.batchId }) { batch ->
                    BatchRow(batch, state.now, undoing = batch.batchId in state.undoing) { onUndo(batch.batchId) }
                }
            }
        }
    }
}

/** Whole days left before the purge, rounded up, so a batch trashed a minute ago shows 30, not 29. */
internal fun daysLeft(purgedAt: Instant, now: Instant): Long {
    val hours = Duration.between(now, purgedAt).toHours().coerceAtLeast(0)
    return (hours + HOURS_PER_DAY - 1) / HOURS_PER_DAY
}

private const val HOURS_PER_DAY = 24L

/** What was done, to which files, and how long it can be taken back. */
@Composable
private fun BatchRow(batch: FileBatch, now: Instant, undoing: Boolean, onUndo: () -> Unit) {
    val count = batch.fileCount
    val first = batch.entries.first()
    val days = daysLeft(batch.purgedAt, now).toInt()
    val newPath = File(first.afterPath.orEmpty())
    val title = when (batch.type) {
        ActionType.ARCHIVE -> pluralStringResource(R.plurals.review_archived_title, count, count)
        ActionType.TRASH -> pluralStringResource(R.plurals.review_trashed_title, count, count)
        ActionType.MOVE -> stringResource(R.string.history_moved, newPath.parentFile?.name.orEmpty())
        ActionType.RENAME -> stringResource(R.string.history_renamed)
    }
    val which = when {
        batch.type == ActionType.ARCHIVE -> batch.entries.firstNotNullOfOrNull { it.archivePath }?.let { File(it).name }.orEmpty()
        count > 1 -> pluralStringResource(R.plurals.trash_and_more, count - 1, first.displayName, count - 1)
        batch.type == ActionType.TRASH -> first.displayName
        else -> stringResource(R.string.history_new_name, first.displayName, newPath.name)
    }
    val until = when (batch.type) {
        ActionType.ARCHIVE -> pluralStringResource(R.plurals.trash_archive_days_left, days, days)
        ActionType.TRASH -> pluralStringResource(R.plurals.trash_days_left, days, days)
        ActionType.MOVE, ActionType.RENAME -> null
    }
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            listOfNotNull(which, until).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onUndo, enabled = !undoing) { Text(stringResource(R.string.action_undo)) }
    }
}
