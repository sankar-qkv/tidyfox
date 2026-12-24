package app.tidyfox.ui.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.SubjectFiles
import app.tidyfox.core.model.ActionReason
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.preview.DocCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

data class SubjectUiState(
    val content: SubjectFiles? = null,
    val isOld: Boolean = false,
    /** Null outside debug builds. */
    val marks: GroupCheck.Marks? = null,
    val loading: Boolean = true,
)

@HiltViewModel
class SubjectViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val groups: GroupIndex,
    private val drafts: FileDraftPlans,
    private val check: GroupCheck,
    clock: Clock,
) : ViewModel() {

    private val subjectId: Long = checkNotNull(savedState.get<Long>(KEY_SUBJECT_ID)) { "subjectId missing" }

    val uiState: StateFlow<SubjectUiState> = combine(groups.observeSubject(subjectId), check.marks) { content, marks ->
        SubjectUiState(content, content?.subject?.isOld(clock) ?: false, marks.takeIf { check.isEnabled }, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubjectUiState())

    fun rename(name: String?) {
        viewModelScope.launch { groups.rename(subjectId, name) }
    }

    fun toggleWrong(fileId: Long) = check.toggleWrong(fileId)

    fun toggleChecked() = check.toggleChecked(subjectId)

    /** Hands an old subject's files to review; returns the draft's id, or null when there is nothing to offer. */
    fun startReview(): String? {
        val state = uiState.value
        val content = state.content?.takeIf { state.isOld } ?: return null
        val files = content.files.map { it.file }.filter { !it.isFavorite && !it.isPickedFolderFile }
        if (files.isEmpty()) return null
        return drafts.put(
            FilePlan(
                operation = FileOperation.Trash,
                items = files.map { PlannedFile(it, ActionReason.OLD_SUBJECT, pickedByHand = false) },
                title = content.subject.name,
            ),
        )
    }

    internal companion object {
        const val KEY_SUBJECT_ID = "subjectId"
    }
}

@Composable
fun SubjectRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, onReview: (String) -> Unit, viewModel: SubjectViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SubjectScreen(
        state = state,
        onBack = onBack,
        onFileClick = onFileClick,
        onRename = viewModel::rename,
        onReview = { viewModel.startReview()?.let(onReview) },
        onToggleWrong = viewModel::toggleWrong,
        onToggleChecked = viewModel::toggleChecked,
    )
}

/** One subject's files, newest first. An old subject can be sent to review, where the user decides. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectScreen(
    state: SubjectUiState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onRename: (String?) -> Unit,
    onReview: () -> Unit,
    onToggleWrong: (Long) -> Unit = {},
    onToggleChecked: () -> Unit = {},
) {
    val content = state.content
    var renaming by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { BackTopBar(content?.subject?.name.orEmpty(), onBack) }) { padding ->
        if (content == null) {
            if (!state.loading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.subject_gone), style = MaterialTheme.typography.bodyLarge)
                }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(subjectFacts(content.subject, state.isOld), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (state.isOld) Button(onClick = onReview) { Text(stringResource(R.string.old_review)) }
                        OutlinedButton(onClick = { renaming = true }) { Text(stringResource(R.string.subject_rename)) }
                        if (state.marks != null) {
                            FilterChip(
                                selected = content.subject.id in state.marks.checkedSubjects,
                                onClick = onToggleChecked,
                                label = { Text(stringResource(R.string.group_check_done)) },
                            )
                        }
                    }
                }
            }
            items(content.files, key = { it.file.id }) { item ->
                DocCard(item, onClick = { onFileClick(item.file.id) })
                if (state.marks != null) {
                    FilterChip(
                        selected = item.file.id in state.marks.wrongFiles,
                        onClick = { onToggleWrong(item.file.id) },
                        label = { Text(stringResource(R.string.group_check_wrong)) },
                        modifier = Modifier.padding(start = 94.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(start = 94.dp))
            }
        }
        if (renaming) {
            RenameDialog(
                current = content.subject.name,
                canReset = content.subject.isNamedByUser,
                onRename = {
                    renaming = false
                    onRename(it)
                },
                onDismiss = { renaming = false },
            )
        }
    }
}

@Composable
private fun RenameDialog(current: String, canReset: Boolean, onRename: (String?) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.subject_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.testTag("subjectName"))
                Text(stringResource(R.string.subject_rename_explain), style = MaterialTheme.typography.bodySmall)
                if (canReset) TextButton(onClick = { onRename(null) }) { Text(stringResource(R.string.subject_rename_reset)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRename(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.subject_rename_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
