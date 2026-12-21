package app.tidyfox.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.kindLabel

@Composable
fun PickFilesRoute(onBack: () -> Unit, onReview: (String) -> Unit, viewModel: PickFilesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PickFilesScreen(
        state = state,
        onBack = onBack,
        onToggle = viewModel::toggle,
        onClear = viewModel::clear,
        onKind = viewModel::showKind,
        onReview = { viewModel.startReview()?.let(onReview) },
    )
}

@Composable
fun PickFilesScreen(
    state: PickFilesUiState,
    onBack: () -> Unit,
    onToggle: (Long) -> Unit,
    onClear: () -> Unit,
    onKind: (FileKind?) -> Unit,
    onReview: () -> Unit,
) {
    // Back first clears a selection, so a stray swipe never loses nothing more than a tick.
    BackHandler(enabled = state.selected.isNotEmpty(), onBack = onClear)
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.pick_title), onBack) },
        bottomBar = {
            if (state.selected.isNotEmpty()) SelectionBar(state.selected.size, state.selectedBytes, onClear, onReview)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = state.kind == null, onClick = { onKind(null) }, label = { Text(stringResource(R.string.kind_all)) })
                FileKind.entries.forEach { kind ->
                    FilterChip(selected = state.kind == kind, onClick = { onKind(kind) }, label = { Text(kindLabel(kind)) })
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                state.shown.isEmpty() -> Text(
                    stringResource(R.string.pick_empty),
                    modifier = Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.shown, key = { it.id }) { file ->
                        FileRow(file, checked = file.id in state.selected, onCheckedChange = { onToggle(file.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, bytes: Long, onClear: () -> Unit, onReview: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.selection_summary, pluralStringResource(R.plurals.selected_count, count, count), fileSize(bytes)),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            TextButton(onClick = onClear) { Text(stringResource(R.string.action_clear)) }
            Button(onClick = onReview) { Text(stringResource(R.string.action_review)) }
        }
    }
}
