package app.tidyfox.ui.photos.trash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.actions.photos.PhotoTrashBatch
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.photos.common.ConsentEffect
import app.tidyfox.ui.common.fileSize
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

@Composable
fun PhotoTrashRoute(onBack: () -> Unit, viewModel: PhotoTrashViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val consent by viewModel.consent.collectAsStateWithLifecycle()
    ConsentEffect(consent, onLaunched = viewModel::onConsentLaunched, onResult = viewModel::onConsentResult)
    PhotoTrashScreen(
        state = state,
        now = Instant.now(),
        onBack = onBack,
        onRestore = viewModel::restore,
        onMessageShown = viewModel::onMessageShown,
    )
}

@Composable
fun PhotoTrashScreen(
    state: PhotoTrashUiState,
    now: Instant,
    onBack: () -> Unit,
    onRestore: (String) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val restoredMessage = state.lastRestore?.let {
        pluralStringResource(R.plurals.restored_title, it.succeeded, it.succeeded)
    }
    val failedMessage = stringResource(R.string.restore_failed)
    LaunchedEffect(restoredMessage, state.restoreFailed) {
        val message = restoredMessage ?: failedMessage.takeIf { state.restoreFailed } ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        onMessageShown()
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.trash_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val batches = state.batches
        when {
            batches == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { CircularProgressIndicator() }
            batches.isEmpty() -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.trash_empty_title), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(R.string.trash_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "intro") {
                    Text(
                        stringResource(R.string.trash_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                items(batches, key = { it.batchId }) { batch ->
                    BatchCard(
                        batch = batch,
                        now = now,
                        restoring = state.restoringBatchId == batch.batchId,
                        restoreEnabled = state.restoringBatchId == null,
                        onRestore = { onRestore(batch.batchId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchCard(batch: PhotoTrashBatch, now: Instant, restoring: Boolean, restoreEnabled: Boolean, onRestore: () -> Unit) {
    val date = remember(batch.trashedAt) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(batch.trashedAt)
    }
    // Rounded up, so a batch trashed a minute ago shows the full 30 days.
    val hoursLeft = ChronoUnit.HOURS.between(now, batch.expiresAt).coerceAtLeast(0)
    val daysLeft = ((hoursLeft + HOURS_PER_DAY - 1) / HOURS_PER_DAY).toInt()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${pluralStringResource(R.plurals.file_count, batch.fileCount, batch.fileCount)} · ${fileSize(batch.totalBytes)}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(R.string.trash_batch_moved, date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        pluralStringResource(R.plurals.trash_days_left, daysLeft, daysLeft),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (restoring) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                } else {
                    FilledTonalButton(onClick = onRestore, enabled = restoreEnabled) {
                        Icon(painterResource(R.drawable.ic_restore), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.action_restore), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                batch.entries.take(PREVIEW_COUNT).forEach { entry ->
                    AsyncImage(
                        model = entry.uri,
                        contentDescription = entry.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
                if (batch.fileCount > PREVIEW_COUNT) {
                    Box(
                        Modifier.size(48.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+${batch.fileCount - PREVIEW_COUNT}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

private const val PREVIEW_COUNT = 5
private const val HOURS_PER_DAY = 24L
