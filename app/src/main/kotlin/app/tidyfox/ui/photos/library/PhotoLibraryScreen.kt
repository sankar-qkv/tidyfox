package app.tidyfox.ui.photos.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.photos.common.MediaTile
import app.tidyfox.ui.common.fileSize

@Composable
fun PhotoLibraryRoute(
    onBack: () -> Unit,
    onReview: (planId: String) -> Unit,
    viewModel: PhotoLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PhotoLibraryScreen(
        state = state,
        onBack = onBack,
        onToggle = viewModel::toggle,
        onClearSelection = viewModel::clearSelection,
        onReview = { viewModel.startReview()?.let(onReview) },
    )
}

/** Every photo and video, newest first, to pick from by hand. */
@Composable
fun PhotoLibraryScreen(
    state: PhotoLibraryUiState,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onClearSelection: () -> Unit,
    onReview: () -> Unit,
) {
    val selectedCount = (state as? PhotoLibraryUiState.Ready)?.selected?.size ?: 0
    // Back first clears a selection, like the system photo picker.
    BackHandler(enabled = selectedCount > 0, onBack = onClearSelection)

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.library_title), onBack) },
        bottomBar = {
            if (state is PhotoLibraryUiState.Ready && selectedCount > 0) {
                SelectionBar(selectedCount, state.selectedBytes, onClearSelection, onReview)
            }
        },
    ) { padding ->
        when (state) {
            PhotoLibraryUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            is PhotoLibraryUiState.Ready -> if (state.files.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                    Text(stringResource(R.string.home_empty_title), textAlign = TextAlign.Center)
                }
            } else {
                Column(Modifier.padding(padding)) {
                    Text(
                        text = stringResource(R.string.library_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        contentPadding = PaddingValues(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(state.files, key = { it.id }) { item ->
                            MediaTile(item = item, selected = item.id in state.selected, onToggle = { onToggle(item.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, bytes: Long, onClear: () -> Unit, onReview: () -> Unit) {
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(pluralStringResource(R.plurals.selected_count, count, count), style = MaterialTheme.typography.titleSmall)
                Text(fileSize(bytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onClear) { Text(stringResource(R.string.action_clear)) }
            Button(onClick = onReview) { Text(stringResource(R.string.action_review)) }
        }
    }
}
