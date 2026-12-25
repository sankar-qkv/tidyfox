package app.tidyfox.ui.file

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.index.SimilarFiles
import app.tidyfox.ui.common.FileIntents
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.common.monthYear
import app.tidyfox.ui.downloads.KeepDialog
import app.tidyfox.ui.downloads.KeepFor
import app.tidyfox.ui.downloads.RenameHost
import app.tidyfox.ui.downloads.Renaming
import app.tidyfox.ui.downloads.dayText
import app.tidyfox.ui.downloads.suggestedName
import app.tidyfox.ui.downloads.today
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.EmptyNote
import app.tidyfox.ui.dusk.SheetEdge
import app.tidyfox.ui.dusk.WideButton
import app.tidyfox.ui.preview.DocCard
import app.tidyfox.ui.preview.DocThumbnailImage
import app.tidyfox.ui.preview.docFacts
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

/** One file: its first page, what it is, and what can be done with it. */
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
    DuskSheetScreen(item?.file?.name.orEmpty(), onBack, snackbar = { SnackbarHost(snackbar) }) {
        if (item == null) {
            if (!state.loading) EmptyNote(stringResource(R.string.file_gone))
            return@DuskSheetScreen
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp)) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DocThumbnailImage(item.file, Modifier.padding(bottom = 18.dp).widthIn(max = 220.dp).fillMaxWidth().heightIn(min = 130.dp, max = 290.dp))
                Text(
                    item.doc?.title ?: item.file.name,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Quiet(stringResource(R.string.list_two, docFacts(item), fileSize(item.file.sizeBytes)))
                Quiet(
                    stringResource(
                        R.string.list_two,
                        folderLabel(item.file.folder),
                        stringResource(R.string.file_modified, monthYear(item.file.dateModified, LocalLocale.current.platformLocale)),
                    ),
                )
                WideButton({ onOpen(item) }, Modifier.padding(top = 18.dp)) { Text(stringResource(R.string.file_open)) }
            }
            if (!item.file.isPickedFolderFile) {
                Spacer(Modifier.height(12.dp))
                Choice(stringResource(R.string.file_show_folder)) { onShowFolder(item) }
                FileCare(item, state.keepUntil, onRename, onKeepFor)
            }
            RelatedFiles(stringResource(R.string.file_copies), state.copies, onFileClick)
            RelatedFiles(stringResource(R.string.file_similar), state.similar, onFileClick)
        }
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

/** One thing to do with the file, with how it stands now underneath. */
@Composable
private fun Choice(title: String, note: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 28.dp, vertical = 13.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A better name if the file needs one, and the day the user may be done with it. */
@Composable
private fun FileCare(item: IndexedDoc, keepUntil: LocalDate?, onRename: () -> Unit, onKeepFor: (KeepFor?) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Choice(stringResource(R.string.names_rename), item.suggestedName()?.let { stringResource(R.string.names_suggested, it) }, onRename)
    Choice(
        stringResource(if (keepUntil == null) R.string.keep_set else R.string.keep_change),
        keepUntil?.let { stringResource(R.string.keeping_until, dayText(it)) },
    ) { choosing = true }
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
    Text(
        title,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = SheetEdge, end = SheetEdge, top = 28.dp, bottom = 6.dp).semantics { heading() },
    )
    files.forEach { DocCard(it, onClick = { onFileClick(it.file.id) }) }
}
