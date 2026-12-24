package app.tidyfox.ui.file

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.BuildConfig
import app.tidyfox.R
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.index.SimilarFiles
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.FileIntents
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.downloads.KeepDialog
import app.tidyfox.ui.downloads.KeepFor
import app.tidyfox.ui.downloads.RenameHost
import app.tidyfox.ui.downloads.Renaming
import app.tidyfox.ui.downloads.dayText
import app.tidyfox.ui.downloads.suggestedName
import app.tidyfox.ui.downloads.today
import app.tidyfox.ui.preview.DocCard
import app.tidyfox.ui.preview.DocThumbnailImage
import app.tidyfox.ui.preview.docFacts
import app.tidyfox.ui.preview.titleSourceLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FileUiState(
    val item: IndexedDoc? = null,
    val loading: Boolean = true,
    /** Files with the same text as this one. */
    val copies: List<IndexedDoc> = emptyList(),
    /** Files about the same thing, closest first. */
    val similar: List<IndexedDoc> = emptyList(),
    val keepUntil: LocalDate? = null,
)

@HiltViewModel
class FileViewModel @Inject constructor(
    savedState: SavedStateHandle,
    textIndex: TextIndex,
    groups: GroupIndex,
    similarFiles: SimilarFiles,
    private val notes: FileNotes,
    private val clock: Clock,
    val renaming: Renaming,
) : ViewModel() {

    private val fileId: Long = checkNotNull(savedState.get<Long>(KEY_FILE_ID)) { "fileId missing" }

    private val copies = groups.observeCopySets().map { sets ->
        val set = sets.firstOrNull { set -> set.keep.file.id == fileId || set.copies.any { it.doc.file.id == fileId } }
        set?.let { listOf(it.keep) + it.copies.map { copy -> copy.doc } }.orEmpty().filter { it.file.id != fileId }
    }.distinctUntilChanged()

    private val related = copies.map { copies ->
        val ids = similarFiles.of(fileId, except = copies.mapTo(HashSet()) { it.file.id })
        copies to ids.mapNotNull { textIndex.observeFile(it).first() }
    }.onStart { emit(emptyList<IndexedDoc>() to emptyList()) }

    private val keepUntil = notes.observe().map { all -> all.firstOrNull { it.item.file.id == fileId }?.keepUntil }.distinctUntilChanged()

    val uiState: StateFlow<FileUiState> = combine(textIndex.observeFile(fileId), related, keepUntil) { item, (copies, similar), day ->
        FileUiState(item, loading = false, copies, similar, day)
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FileUiState())

    fun rename() {
        val item = uiState.value.item ?: return
        renaming.start(viewModelScope, item.file, item.suggestedName())
    }

    fun keepFor(choice: KeepFor?) {
        viewModelScope.launch { notes.keepUntil(fileId, choice?.from(clock.today())) }
    }

    internal companion object {
        const val KEY_FILE_ID = "fileId"
    }
}

@Composable
fun FileRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: FileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cannotOpen = stringResource(R.string.file_cannot_open)
    val cannotShowFolder = stringResource(R.string.file_cannot_show_folder)
    FileScreen(
        state = state,
        snackbar = snackbar,
        onBack = onBack,
        onOpen = { item -> if (!FileIntents.open(context, item.file)) scope.launch { snackbar.showSnackbar(cannotOpen) } },
        onShowFolder = { item ->
            if (!FileIntents.showFolder(context, item.file)) scope.launch { snackbar.showSnackbar(cannotShowFolder) }
        },
        onFileClick = onFileClick,
        onRename = viewModel::rename,
        onKeepFor = viewModel::keepFor,
    )
    RenameHost(viewModel.renaming, viewModel.viewModelScope, snackbar)
}

/** One file's preview card in full, with ways to open it or see where it lives. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileScreen(
    state: FileUiState,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (IndexedDoc) -> Unit,
    onShowFolder: (IndexedDoc) -> Unit,
    onFileClick: (Long) -> Unit = {},
    onRename: () -> Unit = {},
    onKeepFor: (KeepFor?) -> Unit = {},
) {
    val item = state.item
    Scaffold(
        topBar = { BackTopBar(item?.file?.name.orEmpty(), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (item == null) {
            if (!state.loading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.file_gone), style = MaterialTheme.typography.bodyLarge)
                }
            }
            return@Scaffold
        }
        val doc = item.doc
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DocThumbnailImage(
                item.file,
                Modifier.align(Alignment.CenterHorizontally).widthIn(max = 280.dp).fillMaxWidth().heightIn(min = 160.dp, max = 380.dp),
            )
            Text(
                doc?.title ?: item.file.name,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            if (BuildConfig.DEBUG && doc != null) {
                Text(
                    stringResource(R.string.file_title_from, titleSourceLabel(doc.titleSource)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (doc != null && doc.keyPhrases.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    doc.keyPhrases.forEach { phrase -> SuggestionChip(onClick = {}, enabled = false, label = { Text(phrase) }) }
                }
            }
            Text(docFacts(item), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.file_where, folderLabel(item.file.folder), fileSize(item.file.sizeBytes)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onOpen(item) }) { Text(stringResource(R.string.file_open)) }
                if (!item.file.isPickedFolderFile) {
                    OutlinedButton(onClick = { onShowFolder(item) }) { Text(stringResource(R.string.file_show_folder)) }
                }
            }
            if (!item.file.isPickedFolderFile) FileCare(item, state.keepUntil, onRename, onKeepFor)
            RelatedFiles(stringResource(R.string.file_copies), state.copies, onFileClick)
            RelatedFiles(stringResource(R.string.file_similar), state.similar, onFileClick)
        }
    }
}

/** A better name if the file needs one, and the day the user may be done with it. */
@Composable
private fun FileCare(item: IndexedDoc, keepUntil: LocalDate?, onRename: () -> Unit, onKeepFor: (KeepFor?) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Column {
        item.suggestedName()?.let { Text(stringResource(R.string.names_suggested, it), style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick = onRename) { Text(stringResource(R.string.names_rename)) }
        if (keepUntil != null) Text(stringResource(R.string.keeping_until, dayText(keepUntil)), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { choosing = true }) { Text(stringResource(if (keepUntil == null) R.string.keep_set else R.string.keep_change)) }
    }
    if (choosing) {
        KeepDialog(keepUntil, onDismiss = { choosing = false }) {
            onKeepFor(it)
            choosing = false
        }
    }
}

@Composable
private fun RelatedFiles(title: String, files: List<IndexedDoc>, onFileClick: (Long) -> Unit) {
    if (files.isEmpty()) return
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        files.forEach { DocCard(it, onClick = { onFileClick(it.file.id) }) }
    }
}
