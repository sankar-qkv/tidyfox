package app.tidyfox.ui.titlecheck

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.preview.DocThumbnailImage
import app.tidyfox.ui.preview.titleSourceLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

data class TitleCheckUiState(
    val sample: List<IndexedDoc> = emptyList(),
    /** File id to "the title is right". Files not judged yet are absent. */
    val verdicts: Map<Long, Boolean> = emptyMap(),
    val loading: Boolean = true,
) {
    val judged: Int get() = sample.count { it.file.id in verdicts }
    val right: Int get() = sample.count { verdicts[it.file.id] == true }

    /** How many wrong titles came from each source: where to look when tuning. */
    val wrongBySource: Map<TitleSource?, Int>
        get() = sample.filter { verdicts[it.file.id] == false }.groupingBy { it.doc?.titleSource }.eachCount()
}

/**
 * Debug: measures title quality. A fixed random sample of up to
 * [SAMPLE_SIZE] documents; you mark each title right or wrong. The sample
 * and the verdicts are kept on the phone (in app preferences), so the check
 * can be done in several sittings and read off with adb.
 */
@HiltViewModel
class TitleCheckViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val textIndex: TextIndex,
) : ViewModel() {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(TitleCheckUiState())
    val uiState: StateFlow<TitleCheckUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val docs = textIndex.observeDocuments(Int.MAX_VALUE).first().associateBy { it.file.id }
            val saved = prefs.getString(KEY_SAMPLE, null)?.split(',')?.mapNotNull { it.toLongOrNull() }
            val ids = if (saved != null && saved.isNotEmpty() && saved.all { it in docs }) {
                saved
            } else {
                docs.keys.sorted().shuffled(Random(SEED)).take(SAMPLE_SIZE).also { fresh ->
                    prefs.edit {
                        clear()
                        putString(KEY_SAMPLE, fresh.joinToString(","))
                    }
                }
            }
            val verdicts = ids.mapNotNull { id ->
                prefs.getString("$VERDICT$id", null)?.let { id to (it == RIGHT) }
            }.toMap()
            _uiState.value = TitleCheckUiState(ids.map(docs::getValue), verdicts, loading = false)
        }
    }

    fun judge(fileId: Long, right: Boolean) {
        _uiState.update { it.copy(verdicts = it.verdicts + (fileId to right)) }
        val sample = _uiState.value.sample.firstOrNull { it.file.id == fileId }
        prefs.edit {
            putString("$VERDICT$fileId", if (right) RIGHT else WRONG)
            // Kept beside the verdict so it can be read off with adb.
            putString("$SOURCE$fileId", sample?.doc?.titleSource?.name ?: "NONE")
        }
    }

    /** Draws a new sample and forgets every verdict. */
    fun reset() {
        prefs.edit { clear() }
        load()
    }

    private companion object {
        const val PREFS = "title_check"
        const val KEY_SAMPLE = "sample"
        const val VERDICT = "verdict_"
        const val SOURCE = "source_"
        const val RIGHT = "right"
        const val WRONG = "wrong"
        const val SAMPLE_SIZE = 100
        const val SEED = 2026
    }
}

@Composable
fun TitleCheckRoute(onBack: () -> Unit, onFileClick: (Long) -> Unit, viewModel: TitleCheckViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TitleCheckScreen(state, onBack, onFileClick, viewModel::judge, viewModel::reset)
}

@Composable
fun TitleCheckScreen(
    state: TitleCheckUiState,
    onBack: () -> Unit,
    onFileClick: (Long) -> Unit,
    onJudge: (Long, Boolean) -> Unit,
    onReset: () -> Unit,
) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.title_check_title), onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { ScoreCard(state, onReset) }
            itemsIndexed(state.sample, key = { _, item -> item.file.id }) { index, item ->
                SampleRow(index + 1, item, state.verdicts[item.file.id], onFileClick, onJudge)
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ScoreCard(state: TitleCheckUiState, onReset: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.title_check_intro), style = MaterialTheme.typography.bodyMedium)
            val percent = if (state.judged == 0) 0 else state.right * 100 / state.judged
            Text(
                stringResource(R.string.title_check_score, state.judged, state.sample.size, state.right, percent),
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.wrongBySource.isNotEmpty()) {
                // associateWith is inline, so the labels can be read here; joinToString's lambda could not.
                val labels = TitleSource.entries.associateWith { titleSourceLabel(it) }
                Text(
                    stringResource(
                        R.string.title_check_wrong_by_source,
                        state.wrongBySource.entries.sortedByDescending { it.value }.joinToString(", ") { (source, n) ->
                            "${labels.getValue(source ?: TitleSource.FILE_NAME)} $n"
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onReset) { Text(stringResource(R.string.title_check_reset)) }
        }
    }
}

@Composable
private fun SampleRow(number: Int, item: IndexedDoc, verdict: Boolean?, onFileClick: (Long) -> Unit, onJudge: (Long, Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onFileClick(item.file.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DocThumbnailImage(item.file, Modifier.size(width = 48.dp, height = 64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("$number. ${item.doc?.title ?: item.file.name}", style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.title_check_row, titleSourceLabel(item.doc?.titleSource), item.file.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = verdict == true, onClick = { onJudge(item.file.id, true) }, label = { Text(stringResource(R.string.title_check_right)) })
                FilterChip(selected = verdict == false, onClick = { onJudge(item.file.id, false) }, label = { Text(stringResource(R.string.title_check_wrong)) })
            }
        }
    }
}
