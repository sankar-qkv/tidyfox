package app.tidyfox.ui.downloads

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.actions.FileDraftPlans
import app.tidyfox.actions.FileOperation
import app.tidyfox.actions.FilePlan
import app.tidyfox.actions.PlannedFile
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.NotedFile
import app.tidyfox.core.model.ActionReason
import app.tidyfox.notify.Notifier
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.preview.DocCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

data class KeepUntilUiState(
    /** Files whose day has come. They stay where they are until the user reviews them. */
    val due: List<NotedFile> = emptyList(),
    val later: List<NotedFile> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val loading: Boolean = true,
) {
    val selectedFiles: List<NotedFile> get() = due.filter { it.id in selected }
}

internal val NotedFile.id: Long get() = item.file.id

@HiltViewModel
class KeepUntilViewModel @Inject constructor(
    private val notes: FileNotes,
    private val drafts: FileDraftPlans,
    private val notifier: Notifier,
    private val clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    val uiState: StateFlow<KeepUntilUiState> = combine(notes.observe(), savedState.getStateFlow(KEY_FLIPPED, LongArray(0))) { all, flipped ->
        val (due, later) = all.filter { it.keepUntil != null }.sortedBy { it.keepUntil }.partition { it.isDue(clock.today()) }
        val ticked = due.filter { it.startsTicked() != (it.id in flipped) && !it.item.file.isPickedFolderFile }
        KeepUntilUiState(due, later, ticked.mapTo(LinkedHashSet()) { it.id }, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), KeepUntilUiState())

    /** A file changed since its day was set may still be in use, and a favorite is only ever picked by hand. */
    private fun NotedFile.startsTicked() = !changedSinceSet && !item.file.isFavorite

    fun onShown() = notifier.clearDue()

    fun toggle(id: Long) {
        val flipped = savedState.get<LongArray>(KEY_FLIPPED)?.toSet().orEmpty()
        savedState[KEY_FLIPPED] = (if (id in flipped) flipped - id else flipped + id).toLongArray()
    }

    fun change(id: Long, choice: KeepFor?) {
        viewModelScope.launch { notes.keepUntil(id, choice?.from(clock.today())) }
    }

    /** Hands the ticked files to review; returns the draft's id, or null when nothing is ticked. */
    fun startReview(): String? {
        val files = uiState.value.selectedFiles.map { it.item.file }
        if (files.isEmpty()) return null
        return drafts.put(
            FilePlan(FileOperation.Trash, files.map { PlannedFile(it, ActionReason.KEEP_DATE_PASSED, pickedByHand = it.isFavorite) }),
        )
    }

    private companion object {
        /** Files ticked or unticked by hand, against how they start out. */
        const val KEY_FLIPPED = "flipped"
    }
}

@Composable
fun KeepUntilRoute(
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onReview: (String) -> Unit,
    viewModel: KeepUntilViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onShown() }
    KeepUntilScreen(state, onBack, onFileClick, viewModel::toggle, viewModel::change) { viewModel.startReview()?.let(onReview) }
}

@Composable
fun KeepUntilScreen(
    state: KeepUntilUiState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onToggle: (Long) -> Unit,
    onChange: (Long, KeepFor?) -> Unit,
    onReview: () -> Unit,
) {
    var changing by remember { mutableStateOf<NotedFile?>(null) }
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.keeping_title), onBack) },
        bottomBar = { if (state.selected.isNotEmpty()) ReviewBar(state, onReview) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!state.loading && state.due.isEmpty() && state.later.isEmpty()) {
                item { Text(stringResource(R.string.keeping_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) }
            }
            if (state.due.isNotEmpty()) {
                item { Section(R.string.keeping_due_title, R.string.keeping_due_intro) }
                items(state.due, key = { it.id }) { noted ->
                    DatedFile(noted, onFileClick, onChange = { changing = noted }, checked = noted.id in state.selected, onToggle = { onToggle(noted.id) })
                }
            }
            if (state.later.isNotEmpty()) {
                item { Section(R.string.keeping_later_title, R.string.keeping_later_intro) }
                items(state.later, key = { it.id }) { noted -> DatedFile(noted, onFileClick, onChange = { changing = noted }) }
            }
        }
    }
    changing?.let { noted ->
        KeepDialog(noted.keepUntil, onDismiss = { changing = null }) { choice ->
            onChange(noted.id, choice)
            changing = null
        }
    }
}

@Composable
private fun Section(title: Int, intro: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() },
    )
    Text(stringResource(intro), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun DatedFile(noted: NotedFile, onFileClick: (Long) -> Unit, onChange: () -> Unit, checked: Boolean? = null, onToggle: () -> Unit = {}) {
    val name = noted.item.file.name
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (checked != null) {
            Checkbox(
                checked,
                { onToggle() },
                enabled = !noted.item.file.isPickedFolderFile,
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
        DocCard(noted.item, onClick = { onFileClick(noted.id) }, Modifier.weight(1f))
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        val day = noted.keepUntil?.let(::dayText).orEmpty()
        Text(
            stringResource(if (noted.changedSinceSet) R.string.keeping_changed else R.string.keeping_until, day),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onChange) { Text(stringResource(R.string.keep_change)) }
    }
}

@Composable
private fun ReviewBar(state: KeepUntilUiState, onReview: () -> Unit) {
    val files = state.selectedFiles
    Surface(tonalElevation = 3.dp) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(
                    R.string.copies_selected,
                    pluralStringResource(R.plurals.file_count, files.size, files.size),
                    fileSize(files.sumOf { it.item.file.sizeBytes }),
                ),
                modifier = Modifier.weight(1f),
            )
            Button(onClick = onReview, modifier = Modifier.testTag("review")) { Text(stringResource(R.string.copies_review)) }
        }
    }
}
