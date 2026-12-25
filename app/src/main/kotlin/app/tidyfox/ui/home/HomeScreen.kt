package app.tidyfox.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.ui.command.CommandExamples
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.kindLabel
import app.tidyfox.ui.downloads.NotificationCard
import app.tidyfox.ui.theme.TidyfoxTheme
import java.time.Instant

@Composable
fun HomeRoute(
    readOnly: Boolean,
    onAllowAllFilesClick: () -> Unit,
    onPickFolderClick: () -> Unit,
    onPickFilesClick: () -> Unit,
    onTrashClick: () -> Unit,
    onDocumentsClick: () -> Unit,
    onFileClick: (Long) -> Unit,
    onSearchClick: () -> Unit,
    onCommand: (String) -> Unit,
    onSubjectsClick: () -> Unit,
    onCopiesClick: () -> Unit,
    onOldClick: () -> Unit,
    onNewFilesClick: () -> Unit,
    onBetterNamesClick: () -> Unit,
    onKeepUntilClick: () -> Unit,
    onTextIndexClick: (() -> Unit)? = null,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(
        state, readOnly, onAllowAllFilesClick, onPickFolderClick, onPickFilesClick, onTrashClick,
        onDocumentsClick, onFileClick, onSearchClick, onSubjectsClick, onCopiesClick, onOldClick,
        onNewFilesClick, onBetterNamesClick, onKeepUntilClick, onTextIndexClick,
        onCommand = onCommand,
        notificationCard = { NotificationCard() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    readOnly: Boolean,
    onAllowAllFilesClick: () -> Unit,
    onPickFolderClick: () -> Unit,
    onPickFilesClick: () -> Unit,
    onTrashClick: () -> Unit,
    onDocumentsClick: () -> Unit = {},
    onFileClick: (Long) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onSubjectsClick: () -> Unit = {},
    onCopiesClick: () -> Unit = {},
    onOldClick: () -> Unit = {},
    onNewFilesClick: () -> Unit = {},
    onBetterNamesClick: () -> Unit = {},
    onKeepUntilClick: () -> Unit = {},
    /** Debug builds pass this to show the text-index screen; null hides it. */
    onTextIndexClick: (() -> Unit)? = null,
    /** With a sentence to carry out, or empty to type one. */
    onCommand: (String) -> Unit = {},
    notificationCard: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    if (onTextIndexClick != null) {
                        TextButton(onClick = onTextIndexClick) { Text(stringResource(R.string.text_index_open)) }
                    }
                    IconButton(onClick = onSearchClick) {
                        Icon(painterResource(R.drawable.ic_search), contentDescription = stringResource(R.string.search_title))
                    }
                    IconButton(onClick = onTrashClick) {
                        Icon(painterResource(R.drawable.ic_trash), contentDescription = stringResource(R.string.history_title))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (state.isScanning || state.firstScan) {
                item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (readOnly) {
                item { ReadOnlyCard(onAllowAllFilesClick, onPickFolderClick) }
            }
            if (state.fileCount > 0) item { CommandBox(onCommand) }
            item { SummaryCard(state) }
            downloadCards(state.downloads, onNewFilesClick, onKeepUntilClick)
            if (!readOnly && state.fileCount > 0) item { notificationCard() }
            if (state.fileCount > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.home_documents_title), stringResource(R.string.home_documents_body),
                        stringResource(R.string.home_documents_button), onDocumentsClick,
                    )
                }
            }
            val groups = state.groups
            if (groups.subjectCount > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.subjects_title),
                        pluralStringResource(R.plurals.home_subjects_body, groups.subjectCount, groups.subjectCount),
                        stringResource(R.string.home_subjects_button), onSubjectsClick,
                    )
                }
            }
            if (groups.copyCount > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.copies_title),
                        pluralStringResource(R.plurals.home_copies_body, groups.copyCount, groups.copyCount, fileSize(groups.copyBytes)),
                        stringResource(R.string.home_copies_button), onCopiesClick,
                    )
                }
            }
            val unclear = state.downloads.betterNameCount
            if (unclear > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.names_title), pluralStringResource(R.plurals.home_names_body, unclear, unclear),
                        stringResource(R.string.home_names_button), onBetterNamesClick,
                    )
                }
            }
            if (groups.oldCount > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.old_title),
                        pluralStringResource(R.plurals.home_old_body, groups.oldCount, groups.oldCount, fileSize(groups.oldBytes)),
                        stringResource(R.string.home_old_button), onOldClick,
                    )
                }
            }
            if (!readOnly && state.fileCount > 0) {
                item {
                    LinkCard(
                        stringResource(R.string.home_pick_title), stringResource(R.string.home_pick_body),
                        stringResource(R.string.home_pick_button), onPickFilesClick,
                    )
                }
            }
            if (state.largest.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.home_largest_title)) }
                items(state.largest, key = { it.id }) { file -> FileRow(file, Modifier.clickable { onFileClick(file.id) }) }
            }
        }
    }
}

/** Looks like the box it opens, so typing starts on the next screen with the keyboard up. */
@Composable
private fun CommandBox(onCommand: (String) -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
        OutlinedCard(onClick = { onCommand("") }, modifier = Modifier.fillMaxWidth().testTag("commandBox")) {
            Text(
                stringResource(R.string.command_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        CommandExamples(onCommand)
    }
}

/** Questions that wait for the user sit right under the summary. */
private fun LazyListScope.downloadCards(downloads: HomeDownloads, onNewFilesClick: () -> Unit, onKeepUntilClick: () -> Unit) {
    if (downloads.newCount > 0) {
        item {
            LinkCard(
                stringResource(R.string.new_title), pluralStringResource(R.plurals.home_new_body, downloads.newCount, downloads.newCount),
                stringResource(R.string.home_new_button), onNewFilesClick,
            )
        }
    }
    if (downloads.datedCount > 0) {
        item {
            val body = when {
                downloads.dueCount > 0 -> pluralStringResource(R.plurals.home_due_body, downloads.dueCount, downloads.dueCount)
                downloads.dueSoonCount > 0 -> pluralStringResource(R.plurals.home_due_soon_body, downloads.dueSoonCount, downloads.dueSoonCount)
                else -> pluralStringResource(R.plurals.home_dated_body, downloads.datedCount, downloads.datedCount)
            }
            LinkCard(stringResource(R.string.keeping_title), body, stringResource(R.string.home_due_button), onKeepUntilClick)
        }
    }
}

@Composable
private fun SummaryCard(state: HomeUiState) {
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (state.firstScan) {
                    stringResource(R.string.home_first_scan)
                } else {
                    pluralStringResource(R.plurals.home_total, state.fileCount, state.fileCount, fileSize(state.totalBytes))
                },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            state.rows.forEach { KindRow(it) }
            Text(scanLine(state), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun scanLine(state: HomeUiState): String {
    val last = state.lastScan
    return when {
        state.isScanning -> stringResource(R.string.home_scanning)
        last == null -> stringResource(R.string.home_scanning)
        else -> stringResource(
            R.string.home_last_scan,
            pluralStringResource(R.plurals.file_count, last.filesSeen, last.filesSeen),
            String.format(LocalLocale.current.platformLocale, "%.1f", last.duration.toMillis() / 1000.0),
        )
    }
}

@Composable
private fun KindRow(total: KindTotal) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(kindLabel(total.kind), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            pluralStringResource(R.plurals.file_count, total.fileCount, total.fileCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp),
        )
        Text(fileSize(total.totalBytes), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun LinkCard(title: String, body: String, button: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onClick = onClick) { Text(button) }
        }
    }
}

@Composable
private fun ReadOnlyCard(onAllowAllFilesClick: () -> Unit, onPickFolderClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.home_read_only_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.home_read_only_body), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onAllowAllFilesClick) { Text(stringResource(R.string.onboarding_allow_all_files)) }
                TextButton(onClick = onPickFolderClick) { Text(stringResource(R.string.home_add_folder)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

@PreviewLightDark
@Composable
private fun HomePreview() = TidyfoxTheme {
    val t = Instant.parse("2024-11-02T10:15:30Z")
    fun file(id: Long, name: String, size: Long) = FileItem(id, "/s/$name", name, name.substringAfterLast('.'), "Documents/Sem 3", size, t, indexStatus = IndexStatus.PENDING)
    HomeScreen(
        state = HomeUiState(
            totals = listOf(KindTotal(FileKind.PDF, 412, 2_100_000_000), KindTotal(FileKind.SLIDES, 88, 900_000_000), KindTotal(FileKind.OTHER, 4_000, 11_000_000_000)),
            largest = listOf(file(1, "DBMS full notes.pdf", 210_000_000), file(2, "OS unit 4.pptx", 96_000_000)),
            loading = false,
        ),
        readOnly = false, onAllowAllFilesClick = {}, onPickFolderClick = {}, onPickFilesClick = {}, onTrashClick = {},
    )
}
