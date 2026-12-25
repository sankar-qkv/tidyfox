package app.tidyfox.ui.command

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tidyfox.R
import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.Refusal
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.index.FoundFile
import app.tidyfox.index.WhyFound
import app.tidyfox.ui.common.FileRow
import app.tidyfox.ui.common.ReviewPickedButton
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.common.folderLabel
import app.tidyfox.ui.downloads.NameChange
import app.tidyfox.ui.downloads.RenameHost
import app.tidyfox.ui.downloads.suggestedName
import app.tidyfox.ui.dusk.AskField
import app.tidyfox.ui.dusk.DuskSheetScreen
import app.tidyfox.ui.dusk.Papers
import app.tidyfox.ui.dusk.SheetEdge
import app.tidyfox.ui.preview.DocCard
import app.tidyfox.ui.preview.docFacts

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
    DuskSheetScreen(
        title = commandTitle(state),
        onBack = onBack,
        note = if (reviews) stringResource(R.string.command_nothing_yet) else null,
        papers = Papers.Row(sheetsFor(state)),
        bottomBar = if (reviews) ({ ReviewPickedButton(state.tickedFiles.size, onReview) }) else null,
        snackbar = { SnackbarHost(snackbar) },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)) {
            item { AskField(text, onTextChange, onSubmit, Modifier.padding(horizontal = SheetEdge, vertical = 8.dp)) }
            if (state.isLooking) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = SheetEdge)) }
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

/** The answer in one line: how many files are found, or would change. */
@Composable
private fun commandTitle(state: CommandUiState): String {
    val action = state.command?.action
    val found = state.files.size
    val ticked = state.tickedFiles.size
    return when {
        state.refusal != null -> stringResource(R.string.command_refused_title)
        action == null -> stringResource(R.string.home_question)
        state.isLooking || state.needsStudyStart -> stringResource(R.string.command_looking)
        state.asksWhichSubject && found == 0 -> stringResource(R.string.command_which_subject)
        state.failed || found + state.matches.maybe.size == 0 -> stringResource(R.string.command_none_title)
        action == CommandAction.ARCHIVE -> pluralStringResource(R.plurals.files_to_archive, ticked, ticked)
        action == CommandAction.TRASH -> pluralStringResource(R.plurals.files_to_trash, ticked, ticked)
        action == CommandAction.MOVE -> pluralStringResource(R.plurals.files_to_move, ticked, ticked)
        action == CommandAction.RENAME -> pluralStringResource(R.plurals.files_to_rename, found, found)
        else -> pluralStringResource(R.plurals.files_found, found, found)
    }
}

private fun sheetsFor(state: CommandUiState): Int = when {
    state.isLooking -> 0
    state.changesFiles && state.command?.action != CommandAction.RENAME -> state.tickedFiles.size
    else -> state.files.size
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
    val note = when {
        files.isEmpty() && state.asksWhichSubject -> R.string.command_choose_subject
        files.isEmpty() -> R.string.command_nothing
        command.action == CommandAction.RENAME -> R.string.command_rename_intro
        else -> null
    }
    if (note != null) item { Note(stringResource(note)) }
    if (state.matches.favoritesLeftOut > 0) {
        item { Note(pluralStringResource(R.plurals.command_favorites, state.matches.favoritesLeftOut, state.matches.favoritesLeftOut)) }
    }
    items(files, key = { it.file.id }) { found -> FoundRow(found, command, found.file.id in state.ticked, onToggle, onFileClick, onRename) }
    val maybe = state.matches.maybe
    if (maybe.isNotEmpty()) {
        item {
            Text(
                stringResource(if (command.action == CommandAction.FIND) R.string.command_similar_title else R.string.command_maybe_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = SheetEdge, end = SheetEdge, top = 24.dp).semantics { heading() },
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
    CommandAction.FIND -> DocCard(found.item, onClick = { onFileClick(found) }, note = foundFacts(found.item, command))
    CommandAction.RENAME -> RenameRow(found, command.newName, onFileClick, onRename)
    else -> TickRow(found, ticked, onToggle)
}

/** Sentences to start from; also shown when a command was refused. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Examples(onSubmit: (String) -> Unit) {
    Column(Modifier.padding(horizontal = SheetEdge, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.command_intro), style = MaterialTheme.typography.bodyMedium)
        CommandExamples(onSubmit)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommandExamples(onClick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        stringArrayResource(R.array.command_examples).take(4).forEach { example -> SuggestionChip(onClick = { onClick(example) }, label = { Text(example) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhichSubject(state: CommandUiState, onToggleSubject: (Long) -> Unit) {
    Column(Modifier.padding(horizontal = SheetEdge, vertical = 8.dp)) {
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
    val name = newName?.let { if (found.file.ext.isEmpty()) it else "$it.${found.file.ext}" } ?: found.item.suggestedName()
    NameChange(found.item, name, onClick = { onFileClick(found) }) {
        TextButton(onClick = { onRename(found) }) { Text(stringResource(R.string.names_rename)) }
    }
}

/** Its size when the request was about size or the file has no pages to count, otherwise how long it is. */
@Composable
private fun foundFacts(item: IndexedDoc, command: Command): String {
    val aboutSize = command.largestFirst || command.minBytes != null || command.maxBytes != null
    return if (aboutSize || item.doc == null) {
        stringResource(R.string.list_two, item.file.ext.uppercase(), fileSize(item.file.sizeBytes))
    } else {
        docFacts(item)
    }
}

/** Why this file is here, or where it is when there is nothing more to say. */
@Composable
private fun whyText(found: FoundFile): String = when (val why = found.why) {
    WhyFound.Filters, WhyFound.Similar -> folderLabel(found.file.folder)
    WhyFound.Name -> stringResource(R.string.why_name)
    is WhyFound.InSubject -> stringResource(R.string.why_subject, why.subject.name)
    is WhyFound.InText -> stringResource(R.string.why_page, why.page)
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = SheetEdge, vertical = 8.dp))
}

private fun refusalText(why: Refusal): Int = when (why) {
    Refusal.NEGATED -> R.string.refusal_negated
    Refusal.EXCEPTION -> R.string.refusal_exception
    Refusal.TWO_ACTIONS -> R.string.refusal_two_actions
    Refusal.TWO_PERIODS -> R.string.refusal_two_periods
    Refusal.TOO_BROAD -> R.string.refusal_too_broad
    Refusal.UNSUPPORTED -> R.string.refusal_unsupported
}
