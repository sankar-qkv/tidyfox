package app.tidyfox.ui.home

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.dusk.AskField
import app.tidyfox.ui.dusk.DuskIconButton
import app.tidyfox.ui.dusk.DuskTitle
import app.tidyfox.ui.dusk.DuskTopBar
import app.tidyfox.ui.dusk.PaperField
import app.tidyfox.ui.dusk.Papers
import app.tidyfox.ui.dusk.duskBackground
import app.tidyfox.ui.theme.MatchNavigationBar
import app.tidyfox.ui.theme.OnDuskTheme
import app.tidyfox.ui.theme.TidyfoxTheme

@Composable
fun HomeRoute(
    readOnly: Boolean,
    onAllowAllFilesClick: () -> Unit,
    onPickFolderClick: () -> Unit,
    onCommand: (String) -> Unit,
    onStorageClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onNewFilesClick: () -> Unit,
    onKeepUntilClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(state, readOnly, onAllowAllFilesClick, onPickFolderClick, onCommand, onStorageClick, onBrowseClick, onNewFilesClick, onKeepUntilClick)
}

/** One question and a place to answer it. Everything else is behind the browse button. */
@Composable
fun HomeScreen(
    state: HomeUiState,
    readOnly: Boolean,
    onAllowAllFilesClick: () -> Unit,
    onPickFolderClick: () -> Unit,
    onCommand: (String) -> Unit,
    onStorageClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onNewFilesClick: () -> Unit,
    onKeepUntilClick: () -> Unit,
) = OnDuskTheme {
    MatchNavigationBar()
    // Shown from the start, so nothing jumps when the counts arrive a moment later.
    val canAsk = state.loading || state.fileCount > 0
    var typed by rememberSaveable { mutableStateOf("") }
    BoxWithConstraints(Modifier.fillMaxSize().duskBackground()) {
        PaperField(Papers.Loose(), Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            DuskTopBar { DuskIconButton(R.drawable.ic_browse, stringResource(R.string.browse_open), onBrowseClick) }
            BoxWithConstraints(Modifier.weight(1f)) {
                // Clear of the sheets that float above, where there is room for both.
                val lead = ((maxHeight - 420.dp) / 2).coerceIn(0.dp, 96.dp)
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(top = lead),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (state.firstScan && !state.loading) {
                        DuskTitle(stringResource(R.string.home_first_scan), Modifier.padding(horizontal = 28.dp).widthIn(max = 320.dp))
                        LinearProgressIndicator(Modifier.padding(top = 24.dp).widthIn(max = 180.dp))
                    } else {
                        DuskTitle(stringResource(R.string.home_question), Modifier.padding(horizontal = 28.dp).widthIn(max = 320.dp))
                        TextButton(onClick = onStorageClick, enabled = !state.loading, modifier = Modifier.padding(top = 4.dp).alpha(if (state.loading) 0f else 1f)) {
                            Text(
                                pluralStringResource(R.plurals.home_total, state.fileCount, state.fileCount, fileSize(state.totalBytes)),
                                textDecoration = TextDecoration.Underline,
                            )
                        }
                    }
                    if (readOnly) ReadOnlyNotice(onAllowAllFilesClick, onPickFolderClick)
                    Waiting(state.downloads, onNewFilesClick, onKeepUntilClick)
                    if (canAsk) {
                        Spacer(Modifier.height(24.dp))
                        Examples(onCommand)
                    }
                }
            }
            if (canAsk) {
                AskField(
                    typed,
                    onTextChange = { typed = it },
                    onSend = {
                        typed = ""
                        onCommand(it)
                    },
                    Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    hints = stringArrayResource(R.array.home_hints).asList(),
                )
            }
        }
    }
}

/** Requests to start from, in two rows that slide together. */
@Composable
private fun Examples(onCommand: (String) -> Unit) {
    val examples = stringArrayResource(R.array.command_examples)
    Column(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        examples.toList().chunked((examples.size + 1) / 2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { example -> Pill(example, onClick = { onCommand(example) }) }
            }
        }
    }
}

/** Files that wait for the user's answer. Nothing happens to them until then. */
@Composable
private fun Waiting(downloads: HomeDownloads, onNewFilesClick: () -> Unit, onKeepUntilClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (downloads.newCount > 0) {
            WaitingLine(pluralStringResource(R.plurals.home_new_body, downloads.newCount, downloads.newCount), onNewFilesClick)
        }
        if (downloads.dueCount > 0) {
            WaitingLine(pluralStringResource(R.plurals.home_due_body, downloads.dueCount, downloads.dueCount), onKeepUntilClick)
        }
    }
}

@Composable
private fun WaitingLine(text: String, onClick: () -> Unit) {
    TextButton(onClick) { Text(text, color = MaterialTheme.colorScheme.tertiary, textAlign = TextAlign.Center) }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
    }
}

@Composable
private fun ReadOnlyNotice(onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) {
    Surface(
        Modifier.padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.home_read_only_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.home_read_only_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onAllowAllFilesClick) { Text(stringResource(R.string.onboarding_allow_all_files)) }
            TextButton(onClick = onPickFolderClick) { Text(stringResource(R.string.home_add_folder)) }
        }
    }
}

@PreviewLightDark
@Composable
private fun HomePreview() = TidyfoxTheme {
    HomeScreen(
        HomeUiState(totals = listOf(KindTotal(FileKind.PDF, 412, 2_100_000_000), KindTotal(FileKind.OTHER, 4_000, 11_000_000_000)), loading = false),
        readOnly = false, {}, {}, {}, {}, {}, {}, {},
    )
}
