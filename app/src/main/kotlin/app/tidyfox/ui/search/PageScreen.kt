package app.tidyfox.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.index.wordsFound
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.FileIntents
import app.tidyfox.ui.preview.DocThumbnail
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PageUiState(
    val file: FileItem? = null,
    val title: String = "",
    val pageCount: Int = 0,
    /** Text by 1-based page, as Tidyfox read it. */
    val text: Map<Int, String> = emptyMap(),
    val loading: Boolean = true,
)

@HiltViewModel
class PageViewModel @Inject constructor(savedState: SavedStateHandle, textIndex: TextIndex) : ViewModel() {

    private val fileId: Long = checkNotNull(savedState.get<Long>("fileId")) { "fileId missing" }
    val firstPage: Int = checkNotNull(savedState.get<Int>("page")) { "page missing" }
    val query: String = savedState.get<String>("query").orEmpty()

    val uiState: StateFlow<PageUiState> = textIndex.observeFile(fileId).map { item ->
        val doc = item?.doc ?: return@map PageUiState(loading = false)
        val text = textIndex.chunks(fileId).groupBy({ it.page }, { it.text }).mapValues { (_, parts) -> parts.joinToString("\n") }
        PageUiState(item.file, doc.title ?: item.file.name, doc.pageCount, text, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PageUiState())
}

@Composable
fun PageRoute(onBack: () -> Unit, viewModel: PageViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val cannotOpen = stringResource(R.string.file_cannot_open)
    PageScreen(
        state, viewModel.firstPage, viewModel.query, snackbar, onBack,
        onOpen = { file -> if (!FileIntents.open(context, file)) scope.launch { snackbar.showSnackbar(cannotOpen) } },
    )
}

/**
 * A document at the page a search found; swipe for the others. Viewer apps
 * cannot be told which page to open, so Tidyfox draws PDF pages itself.
 * Android cannot draw slides or Word pages: those show the text instead.
 */
@Composable
fun PageScreen(
    state: PageUiState,
    firstPage: Int,
    query: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpen: (FileItem) -> Unit,
) {
    val file = state.file
    if (file == null || state.pageCount == 0) {
        Scaffold(topBar = { BackTopBar("", onBack) }) { padding ->
            if (!state.loading) Text(stringResource(R.string.file_gone), Modifier.padding(padding).padding(32.dp))
        }
        return
    }
    val pager = rememberPagerState(initialPage = (firstPage - 1).coerceIn(0, state.pageCount - 1)) { state.pageCount }
    Scaffold(
        topBar = { BackTopBar(state.title, onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            BottomAppBar {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val label = if (file.ext.lowercase() == "pptx") R.string.slide_of else R.string.page_of
                    Text(stringResource(label, pager.currentPage + 1, state.pageCount), Modifier.weight(1f))
                    Button(onClick = { onOpen(file) }) { Text(stringResource(R.string.file_open)) }
                }
            }
        },
    ) { padding ->
        HorizontalPager(pager, Modifier.fillMaxSize().padding(padding), verticalAlignment = Alignment.Top) { index ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (file.ext.lowercase() == "pdf") PagePicture(file, index + 1) else PageText(state.text[index + 1], query)
            }
        }
    }
}

@Composable
private fun PagePicture(file: FileItem, page: Int) {
    AsyncImage(
        model = DocThumbnail(file, page),
        contentDescription = stringResource(R.string.page_picture, page),
        contentScale = ContentScale.FillWidth,
        // The height is unknown until the page is drawn; without a minimum the image would never load.
        modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp).background(Color.White),
    )
}

@Composable
private fun PageText(text: String?, query: String) {
    if (text == null) {
        Text(stringResource(R.string.page_no_text), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        SelectionContainer {
            Text(highlighted(text, wordsFound(query, text)), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}
