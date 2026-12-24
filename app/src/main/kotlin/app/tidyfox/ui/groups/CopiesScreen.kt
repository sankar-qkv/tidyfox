package app.tidyfox.ui.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileKeepGroup
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.PlannedFile
import app.tidyfox.core.db.CopyFile
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.CopySetFiles
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.preview.DocThumbnailImage
import app.tidyfox.ui.preview.docFacts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class CopiesUiState(
    val sets: List<CopySetFiles> = emptyList(),
    /** Nearly the same, but each has something of its own: shown, never offered for removal. */
    val similar: List<List<IndexedDoc>> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val loading: Boolean = true,
) {
    /** What "Select all copies" ticks: never a file worth keeping, a favorite or a read-only file. */
    val suggested: Set<Long>
        get() = sets.flatMap { it.copies }.map { it.doc.file }.filter { !it.isFavorite && !it.isPickedFolderFile }.mapTo(LinkedHashSet()) { it.id }

    val selectedFiles: List<FileItem> get() = sets.flatMap { it.files }.filter { it.id in selected }

    /** One file of every set must stay, so the last unticked one cannot be ticked. */
    fun canToggle(set: CopySetFiles, file: FileItem): Boolean =
        !file.isPickedFolderFile && (file.id in selected || set.files.count { it.id !in selected } > 1)
}

internal val CopySetFiles.files: List<FileItem> get() = listOf(keep.file) + copies.map { it.doc.file }

@HiltViewModel
class CopiesViewModel @Inject constructor(
    groups: GroupIndex,
    private val drafts: FileDraftPlans,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val uiState: StateFlow<CopiesUiState> = combine(
        groups.observeCopySets(),
        groups.observeSimilarSets(),
        savedState.getStateFlow(KEY_SELECTED, LongArray(0)),
    ) { sets, similar, selected ->
        val listed = sets.flatMapTo(HashSet()) { set -> set.files.map { it.id } }
        CopiesUiState(
            sets = sets.sortedByDescending { set -> set.copies.sumOf { it.doc.file.sizeBytes } },
            similar = similar,
            selected = selected.filterTo(LinkedHashSet()) { it in listed },
            loading = false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CopiesUiState())

    fun toggle(file: FileItem) {
        val state = uiState.value
        val set = state.sets.firstOrNull { file in it.files } ?: return
        if (state.canToggle(set, file)) select(if (file.id in state.selected) state.selected - file.id else state.selected + file.id)
    }

    fun selectSuggested() = select(uiState.value.suggested)

    fun clear() = select(emptySet())

    private fun select(ids: Set<Long>) {
        savedState[KEY_SELECTED] = ids.toLongArray()
    }

    /** Hands the ticked files to review; returns the draft's id, or null when nothing is ticked. */
    fun startReview(): String? {
        val state = uiState.value
        val files = state.selectedFiles
        if (files.isEmpty()) return null
        return drafts.put(
            FilePlan(
                operation = FileOperation.Trash,
                // Only a tap can select a favorite; "Select all copies" leaves them out.
                items = files.map { PlannedFile(it, ActionReason.COPY, pickedByHand = it.isFavorite) },
                keepGroups = state.sets.map { set -> FileKeepGroup(set.files.mapTo(HashSet()) { it.id }) },
            ),
        )
    }

    private companion object {
        const val KEY_SELECTED = "selected"
    }
}

@Composable
fun CopiesRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, onReview: (String) -> Unit, viewModel: CopiesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CopiesScreen(
        state = state,
        onBack = onBack,
        onFileClick = onFileClick,
        onToggle = viewModel::toggle,
        onSelectSuggested = viewModel::selectSuggested,
        onClear = viewModel::clear,
        onReview = { viewModel.startReview()?.let(onReview) },
    )
}

/** Files that say the same thing, side by side. Nothing is ticked until the user ticks it. */
@Composable
fun CopiesScreen(
    state: CopiesUiState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onToggle: (FileItem) -> Unit,
    onSelectSuggested: () -> Unit,
    onClear: () -> Unit,
    onReview: () -> Unit,
) {
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.copies_title), onBack) },
        bottomBar = { if (state.selected.isNotEmpty()) SelectionBar(state, onClear, onReview) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!state.loading) {
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(if (state.sets.isEmpty()) R.string.copies_empty else R.string.copies_intro),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (state.suggested.isNotEmpty()) {
                            TextButton(onClick = onSelectSuggested) {
                                Text(pluralStringResource(R.plurals.copies_select_all, state.suggested.size, state.suggested.size))
                            }
                        }
                    }
                }
            }
            items(state.sets, key = { "copies${it.keep.file.id}" }) { set -> CopySetCard(set, state, onFileClick, onToggle) }
            if (state.similar.isNotEmpty()) {
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.similar_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(stringResource(R.string.similar_intro), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(state.similar, key = { set -> "similar${set.minOf { it.file.id }}" }) { set ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    set.forEach { doc -> FileLine(doc, note = null, onClick = { onFileClick(doc.file.id) }) }
                }
            }
        }
    }
}

@Composable
private fun CopySetCard(set: CopySetFiles, state: CopiesUiState, onFileClick: (Long) -> Unit, onToggle: (FileItem) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        val keepNote = stringResource(
            when {
                set.keep.file.isFavorite -> R.string.copy_keep_favorite
                set.copies.any { it.doc.file.dateModified > set.keep.file.dateModified } -> R.string.copy_keep_own
                else -> R.string.copy_keep_newest
            },
        )
        val rows = listOf(set.keep to keepNote) + set.copies.map { it.doc to copyNote(it) }
        rows.forEach { (doc, note) ->
            FileLine(doc, note, onClick = { onFileClick(doc.file.id) }) {
                val name = doc.file.name
                Checkbox(
                    checked = doc.file.id in state.selected,
                    onCheckedChange = { onToggle(doc.file) },
                    enabled = state.canToggle(set, doc.file),
                    modifier = Modifier.testTag("select${doc.file.id}").semantics { contentDescription = name },
                )
            }
        }
    }
}

@Composable
private fun copyNote(copy: CopyFile): String = when {
    copy.match == CopyMatch.SAME_FILE -> stringResource(R.string.copy_same_file)
    copy.match == CopyMatch.SAME_TEXT || copy.extraWords == 0 -> stringResource(R.string.copy_same_text)
    else -> pluralStringResource(R.plurals.copy_part_of_kept, copy.extraWords, copy.extraWords)
}

/** The file's own name, since that is what tells copies apart. Tapping it shows the file. */
@Composable
private fun FileLine(doc: IndexedDoc, note: String?, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocThumbnailImage(doc.file, Modifier.size(width = 48.dp, height = 64.dp))
        Column(Modifier.weight(1f)) {
            Text(doc.file.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.MiddleEllipsis)
            Text(docFacts(doc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.file_where, folderLabel(doc.file.folder), fileSize(doc.file.sizeBytes)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        trailing()
    }
}

@Composable
private fun SelectionBar(state: CopiesUiState, onClear: () -> Unit, onReview: () -> Unit) {
    val files = state.selectedFiles
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.copies_selected, pluralStringResource(R.plurals.file_count, files.size, files.size), fileSize(files.sumOf { it.sizeBytes })),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClear) { Text(stringResource(R.string.copies_clear)) }
            Button(onClick = onReview) { Text(stringResource(R.string.copies_review)) }
        }
    }
}
