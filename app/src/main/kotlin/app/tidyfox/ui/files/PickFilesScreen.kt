package app.tidyfox.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.ReviewPickedButton
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.kindLabel
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import app.tidyfox.ui.dusk.SheetEdge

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
    val count = state.selected.size
    DuskSheetScreen(
        title = stringResource(R.string.pick_title),
        onBack = onBack,
        note = if (count == 0) {
            null
        } else {
            stringResource(R.string.list_two, pluralStringResource(R.plurals.selected_count, count, count), fileSize(state.selectedBytes))
        },
        bottomBar = if (count == 0) null else ({ ReviewPickedButton(count, onReview) }),
    ) {
        Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SheetEdge),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = state.kind == null, onClick = { onKind(null) }, label = { Text(stringResource(R.string.kind_all)) })
                FileKind.entries.forEach { kind ->
                    FilterChip(selected = state.kind == kind, onClick = { onKind(kind) }, label = { Text(kindLabel(kind)) })
                }
            }
            when {
                state.loading -> Unit
                state.shown.isEmpty() -> EmptyNote(stringResource(R.string.pick_empty))
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(state.shown, key = { it.id }) { file ->
                        FileRow(file, checked = file.id in state.selected, onCheckedChange = { onToggle(file.id) })
                    }
                }
            }
        }
    }
}
