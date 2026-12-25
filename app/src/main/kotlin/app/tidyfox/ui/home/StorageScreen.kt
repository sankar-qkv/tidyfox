package app.tidyfox.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.kindLabel
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.DuskTitle
import app.tidyfox.ui.dusk.DuskTopBar
import app.tidyfox.ui.dusk.GridRow
import app.tidyfox.ui.dusk.Papers
import app.tidyfox.ui.dusk.SheetGrid
import app.tidyfox.ui.dusk.WideButton
import app.tidyfox.ui.dusk.duskBackground
import app.tidyfox.ui.theme.Dusk
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme
import kotlin.math.roundToInt

@Composable
fun StorageRoute(onBack: () -> Unit, onLargestClick: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    StorageScreen(state, onBack, onLargestClick)
}

/** How much room each kind of file takes, as sheets of paper. */
@Composable
fun StorageScreen(state: HomeUiState, onBack: () -> Unit, onLargestClick: () -> Unit) = OnDuskTheme {
    MatchNavigationBar()
    Column(Modifier.fillMaxSize().duskBackground().safeDrawingPadding()) {
        DuskTopBar(onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 32.dp)) {
            DuskTitle(stringResource(R.string.storage_title, fileSize(state.totalBytes)), Modifier.fillMaxWidth().padding(vertical = 16.dp))
            state.rows.filter { it.fileCount > 0 }.forEach { KindRow(it, state.totalBytes) }
            Text(
                scanLine(state),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            )
        }
        if (state.largest.isNotEmpty()) {
            WideButton(onLargestClick, Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) { Text(stringResource(R.string.storage_largest)) }
        }
    }
}

@Composable
private fun KindRow(total: KindTotal, allBytes: Long) {
    val sheets = sheetsFor(total.totalBytes, allBytes)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SheetGrid(sheets, COLUMNS, kindColor(total.kind), Modifier.width(168.dp).height(GridRow * ((sheets + COLUMNS - 1) / COLUMNS)))
        Column(Modifier.weight(1f)) {
            Text(fileSize(total.totalBytes), style = MaterialTheme.typography.titleLarge)
            Text(kindLabel(total.kind), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                pluralStringResource(R.plurals.file_count, total.fileCount, total.fileCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A share of [ALL_SHEETS], but at least one sheet for anything there is. */
internal fun sheetsFor(bytes: Long, allBytes: Long): Int =
    if (allBytes <= 0) 1 else (bytes.toDouble() / allBytes * ALL_SHEETS).roundToInt().coerceAtLeast(1)

private const val ALL_SHEETS = 36
private const val COLUMNS = 6

private fun kindColor(kind: FileKind): Color = when (kind) {
    FileKind.PDF -> Dusk.Lit
    FileKind.SLIDES -> Color.White
    FileKind.OTHER -> Color(0x59FFFFFF)
    FileKind.DOCUMENT -> Color(0xFFB79EE6)
}

@Composable
private fun scanLine(state: HomeUiState): String {
    val last = state.lastScan
    return if (state.isScanning || last == null) {
        stringResource(R.string.home_scanning)
    } else {
        stringResource(
            R.string.home_last_scan,
            pluralStringResource(R.plurals.file_count, last.filesSeen, last.filesSeen),
            String.format(LocalLocale.current.platformLocale, "%.1f", last.duration.toMillis() / 1000.0),
        )
    }
}

@Composable
fun LargestRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LargestScreen(state.largest, onBack, onFileClick)
}

@Composable
fun LargestScreen(files: List<FileItem>, onBack: () -> Unit, onFileClick: (Long) -> Unit) {
    DuskSheetScreen(stringResource(R.string.home_largest_title), onBack, papers = Papers.Row(files.size)) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp)) {
            items(files, key = { it.id }) { file -> FileRow(file, Modifier.clickable { onFileClick(file.id) }) }
        }
    }
}
