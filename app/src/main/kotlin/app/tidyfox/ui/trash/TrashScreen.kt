package app.tidyfox.ui.trash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.fileSize
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.history_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.batches.isEmpty() -> Text(
                stringResource(R.string.history_empty),
                modifier = Modifier.padding(padding).padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Text(stringResource(R.string.trash_explain), style = MaterialTheme.typography.bodyMedium) }
                items(state.batches, key = { it.batchId }) { batch ->
                    val undoing = batch.batchId in state.undoing
                    when (batch.type) {
                        ActionType.RENAME, ActionType.MOVE -> RenameCard(batch, undoing) { onUndo(batch.batchId) }
                        ActionType.TRASH, ActionType.ARCHIVE -> BatchCard(batch, state.now, undoing) { onUndo(batch.batchId) }
                    }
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
private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

/** A rename, or a move to Documents under a new name: always one file, and nothing in the trash. */
@Composable
private fun RenameCard(batch: FileBatch, undoing: Boolean, onUndo: () -> Unit) {
    val entry = batch.entries.first()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (batch.type == ActionType.MOVE) {
                    stringResource(R.string.history_moved, File(entry.afterPath.orEmpty()).parentFile?.name.orEmpty())
                } else {
                    stringResource(R.string.history_renamed)
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                dateFormat.format(batch.appliedAt.atZone(ZoneId.systemDefault())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (batch.entries.size > 1) {
                Text(pluralStringResource(R.plurals.file_count, batch.entries.size, batch.entries.size), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(stringResource(R.string.history_old_name, entry.displayName), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.history_new_name, File(entry.afterPath.orEmpty()).name), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onUndo, enabled = !undoing) { Text(stringResource(R.string.action_undo)) }
            }
        }
    }
}

@Composable
private fun BatchCard(batch: FileBatch, now: Instant, undoing: Boolean, onUndo: () -> Unit) {
    val days = daysLeft(batch.purgedAt, now).toInt()
    val archive = batch.type == ActionType.ARCHIVE
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(
                    if (archive) R.string.trash_batch_archive else R.string.trash_batch_trash,
                    pluralStringResource(R.plurals.file_count, batch.fileCount, batch.fileCount),
                    fileSize(batch.totalBytes),
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                dateFormat.format(batch.appliedAt.atZone(ZoneId.systemDefault())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (archive) {
                batch.entries.firstNotNullOfOrNull { it.archivePath }?.let {
                    Text(File(it).name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
            }
            Text(
                if (archive) {
                    pluralStringResource(R.plurals.trash_archive_days_left, days, days)
                } else {
                    pluralStringResource(R.plurals.trash_days_left, days, days)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            batch.entries.take(PREVIEW_NAMES).forEach {
                Text(it.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
            if (batch.fileCount > PREVIEW_NAMES) {
                val more = batch.fileCount - PREVIEW_NAMES
                Text(pluralStringResource(R.plurals.trash_more_files, more, more), style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = onUndo, enabled = !undoing) {
                    Text(stringResource(if (archive) R.string.trash_unarchive else R.string.trash_restore))
                }
            }
        }
    }
}

private const val PREVIEW_NAMES = 3
