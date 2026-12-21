package app.tidyfox.ui.textindex

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.fileSize

@Composable
fun TextIndexRoute(
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onTitleCheckClick: () -> Unit,
    viewModel: TextIndexViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TextIndexScreen(state, onBack, onFileClick, viewModel::indexNow, onTitleCheckClick)
}

@Composable
fun TextIndexScreen(
    state: TextIndexUiState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onIndexNow: () -> Unit,
    onTitleCheckClick: () -> Unit = {},
) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.text_index_title), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (state.isIndexing) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            item { ProgressCard(state, onIndexNow, onTitleCheckClick) }
            items(state.docs, key = { it.file.id }) { DocRow(it, onClick = { onFileClick(it.file.id) }) }
        }
    }
}

@Composable
private fun ProgressCard(state: TextIndexUiState, onIndexNow: () -> Unit, onTitleCheckClick: () -> Unit) {
    val p = state.progress
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.text_index_counts, p.pending, p.count(IndexStatus.TEXT), p.count(IndexStatus.NEEDS_OCR)), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.text_index_counts_more, p.count(IndexStatus.FAILED), p.count(IndexStatus.SKIPPED)), style = MaterialTheme.typography.bodyMedium)
            state.averageMillis?.let {
                Text(stringResource(R.string.text_index_average, it, state.docs.count { d -> d.doc != null }), style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onIndexNow) { Text(stringResource(R.string.text_index_now)) }
                TextButton(onClick = onTitleCheckClick) { Text(stringResource(R.string.title_check_title)) }
            }
        }
    }
}

@Composable
private fun DocRow(item: IndexedDoc, onClick: () -> Unit) {
    val doc = item.doc
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(item.file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        Text(
            if (doc == null) {
                stringResource(R.string.text_index_row_failed, fileSize(item.file.sizeBytes))
            } else {
                stringResource(
                    R.string.text_index_row,
                    item.file.indexStatus.name,
                    doc.pageCount,
                    doc.charCount,
                    doc.ocrPages.size,
                    doc.extractMillis,
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (doc == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        doc?.title?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
fun TextDetailRoute(onBack: () -> Unit, viewModel: TextDetailViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TextDetailScreen(state, onBack)
}

@Composable
fun TextDetailScreen(state: TextDetailUiState, onBack: () -> Unit) {
    Scaffold(topBar = { BackTopBar(state.file?.name ?: stringResource(R.string.text_index_title), onBack) }) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
                state.doc?.let { doc ->
                    item {
                        Text(
                            stringResource(
                                R.string.text_detail_summary,
                                doc.title ?: "-",
                                doc.pageCount,
                                doc.ocrPages.joinToString(", ").ifEmpty { "-" },
                                state.chunks.size,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (state.chunks.isEmpty()) {
                    item { Text(stringResource(R.string.text_detail_empty), Modifier.padding(top = 16.dp)) }
                }
                items(state.chunks, key = { it.ordinal }) { chunk ->
                    Column(Modifier.padding(top = 16.dp)) {
                        Text(
                            stringResource(R.string.text_detail_chunk, chunk.page, chunk.ordinal + 1, chunk.tokenCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(chunk.text, style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider(Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
    }
}
