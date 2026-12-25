package app.tidyfox.ui.command

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.Refusal
import app.tidyfox.index.FoundFile
import app.tidyfox.index.WhyFound
import app.tidyfox.ui.common.BackTopBar
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.downloads.NameChange
import app.tidyfox.ui.downloads.RenameHost
import app.tidyfox.ui.downloads.suggestedName
import app.tidyfox.ui.preview.DocCard

@Composable
fun CommandRoute(
    onBack: () -> Unit,
    onFileClick: (fileId: Long, page: Int?, topic: String) -> Unit,
    onReview: (String) -> Unit,
    viewModel: CommandViewModel = hiltViewModel(),
) {
    val text by viewModel.text.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    CommandScreen(
        text = text,
        state = state,
        snackbar = snackbar,
        onTextChange = viewModel::onTextChange,
        onSubmit = viewModel::submit,
        onCorrect = viewModel::correct,
        onChangeStudyStart = viewModel::askStudyStart,
        onToggle = viewModel::toggle,
        onToggleSubject = viewModel::toggleSubject,
        onFileClick = { found -> onFileClick(found.file.id, (found.why as? WhyFound.InText)?.page, state.command?.topic.orEmpty()) },
        onRename = viewModel::rename,
        onReview = { viewModel.startReview()?.let(onReview) },
        onBack = onBack,
    )
    if (state.needsStudyStart) StudyStartDialog(onChoose = viewModel::setStudyStart, onDismiss = onBack)
    RenameHost(viewModel.renaming, viewModel.viewModelScope, snackbar)
}

/** A sentence, what it was read as, and the files it means. Nothing changes here: review comes next. */
@Composable
fun CommandScreen(
    text: String,
    state: CommandUiState,
    snackbar: SnackbarHostState,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onCorrect: (Command) -> Unit,
    onChangeStudyStart: () -> Unit,
    onToggle: (Long) -> Unit,
    onToggleSubject: (Long) -> Unit,
    onFileClick: (FoundFile) -> Unit,
    onRename: (FoundFile) -> Unit,
    onReview: () -> Unit,
    onBack: () -> Unit,
) {
    val reviews = state.changesFiles && state.command?.action != CommandAction.RENAME && state.matches.files.size + state.matches.maybe.size > 0
    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.command_title), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (reviews) ReviewBar(state.tickedFiles.size, onReview) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { CommandField(text, onTextChange, onSubmit) }
            if (state.isLooking) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.refusal?.let { why -> item { Note(stringResource(refusalText(why))) } }
            val command = state.command
            when {
                command == null -> item { Examples(onSubmit) }
                state.needsStudyStart -> Unit
                else -> {
                    item { Understood(command, state.dates, onCorrect, onChangeStudyStart) }
                    if (state.failed) item { Note(stringResource(R.string.search_failed)) }
                    if (!state.isLooking && !state.failed) answer(state, command, onToggle, onToggleSubject, onFileClick, onRename)
                }
            }
        }
    }
}

private fun LazyListScope.answer(
    state: CommandUiState,
    command: Command,
    onToggle: (Long) -> Unit,
    onToggleSubject: (Long) -> Unit,
    onFileClick: (FoundFile) -> Unit,
    onRename: (FoundFile) -> Unit,
) {
    if (state.asksWhichSubject) item { WhichSubject(state, onToggleSubject) }
    val files = state.files
    item {
        val count = files.size
        Note(
            when {
                count == 0 && state.asksWhichSubject -> stringResource(R.string.command_choose_subject)
                count == 0 -> stringResource(R.string.command_nothing)
                command.action == CommandAction.FIND -> pluralStringResource(R.plurals.file_count, count, count)
                command.action == CommandAction.RENAME -> stringResource(R.string.command_rename_intro)
                else -> pluralStringResource(R.plurals.command_fits, count, count)
            },
        )
    }
    if (state.matches.favoritesLeftOut > 0) {
        item { Note(pluralStringResource(R.plurals.command_favorites, state.matches.favoritesLeftOut, state.matches.favoritesLeftOut)) }
    }
    items(files, key = { it.file.id }) { found -> FoundRow(found, command, found.file.id in state.ticked, onToggle, onFileClick, onRename) }
    val maybe = state.matches.maybe
    if (maybe.isNotEmpty()) {
        item {
            Text(
                stringResource(if (command.action == CommandAction.FIND) R.string.command_similar_title else R.string.command_maybe_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).semantics { heading() },
            )
        }
        item {
            val note = when (command.action) {
                CommandAction.FIND -> R.string.command_similar_body
                CommandAction.RENAME -> R.string.command_maybe_rename
                else -> R.string.command_maybe_body
            }
            Note(stringResource(note))
        }
        items(maybe, key = { it.file.id }) { found -> FoundRow(found, command, found.file.id in state.ticked, onToggle, onFileClick, onRename) }
    }
}

@Composable
private fun FoundRow(
    found: FoundFile,
    command: Command,
    ticked: Boolean,
    onToggle: (Long) -> Unit,
    onFileClick: (FoundFile) -> Unit,
    onRename: (FoundFile) -> Unit,
) = when (command.action) {
    CommandAction.FIND -> DocCard(found.item, onClick = { onFileClick(found) })
    CommandAction.RENAME -> RenameRow(found, command.newName, onFileClick, onRename)
    else -> TickRow(found, ticked, onToggle)
}

@Composable
private fun CommandField(text: String, onTextChange: (String) -> Unit, onSubmit: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (text.isEmpty()) focus.requestFocus() }
    fun send() {
        keyboard?.hide()
        onSubmit(text)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = { Text(stringResource(R.string.command_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { send() }),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("command"),
        )
        FilledTonalButton(onClick = ::send, enabled = text.isNotBlank()) { Text(stringResource(R.string.command_go)) }
    }
}

/** Sentences to start from; also shown when a command was refused. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Examples(onSubmit: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.command_intro), style = MaterialTheme.typography.bodyMedium)
        CommandExamples(onSubmit)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommandExamples(onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        stringArrayResource(R.array.command_examples).forEach { example -> SuggestionChip(onClick = { onClick(example) }, label = { Text(example) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhichSubject(state: CommandUiState, onToggleSubject: (Long) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.command_which_subject), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.matches.subjects.forEach { subject ->
                val count = state.matches.files.count { (it.why as? WhyFound.InSubject)?.subject?.id == subject.id }
                FilterChip(
                    selected = subject.id in state.chosenSubjects,
                    onClick = { onToggleSubject(subject.id) },
                    label = { Text(stringResource(R.string.command_subject_choice, subject.name, count)) },
                )
            }
        }
    }
}

@Composable
private fun TickRow(found: FoundFile, ticked: Boolean, onToggle: (Long) -> Unit) {
    FileRow(found.file, detail = whyText(found), checked = ticked, onCheckedChange = { onToggle(found.file.id) })
}

@Composable
private fun RenameRow(found: FoundFile, newName: String?, onFileClick: (FoundFile) -> Unit, onRename: (FoundFile) -> Unit) {
    DocCard(found.item, onClick = { onFileClick(found) })
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val name = newName?.let { if (found.file.ext.isEmpty()) it else "$it.${found.file.ext}" } ?: found.item.suggestedName()
        if (name != null) {
            NameChange(found.item, name)
        } else {
            Text(stringResource(R.string.names_now, found.file.name, folderLabel(found.file.folder)), style = MaterialTheme.typography.bodySmall)
        }
        FilledTonalButton(onClick = { onRename(found) }) { Text(stringResource(R.string.names_rename)) }
    }
}

/** Why this file is here, and where it is. */
@Composable
private fun whyText(found: FoundFile): String {
    val folder = folderLabel(found.file.folder)
    val why = when (val why = found.why) {
        WhyFound.Filters, WhyFound.Similar -> return folder
        WhyFound.Name -> stringResource(R.string.why_name)
        is WhyFound.InSubject -> stringResource(R.string.why_subject, why.subject.name)
        is WhyFound.InText -> stringResource(R.string.why_page, why.page)
    }
    return stringResource(R.string.review_reason_line, why, folder)
}

@Composable
private fun ReviewBar(count: Int, onReview: () -> Unit) {
    Surface(tonalElevation = 3.dp) {
        Button(
            onClick = onReview,
            enabled = count > 0,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp).testTag("review"),
        ) { Text(pluralStringResource(R.plurals.command_review, count, count)) }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

private fun refusalText(why: Refusal): Int = when (why) {
    Refusal.NEGATED -> R.string.refusal_negated
    Refusal.EXCEPTION -> R.string.refusal_exception
    Refusal.TWO_ACTIONS -> R.string.refusal_two_actions
    Refusal.TWO_PERIODS -> R.string.refusal_two_periods
    Refusal.TOO_BROAD -> R.string.refusal_too_broad
    Refusal.UNSUPPORTED -> R.string.refusal_unsupported
}
