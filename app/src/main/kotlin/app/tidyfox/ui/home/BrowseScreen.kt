package app.tidyfox.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.ui.common.fileSize
import app.tidyfox.ui.downloads.NotificationCard
import app.tidyfox.ui.dusk.DuskSheetScreen

/** The places the browse list leads to. */
enum class Place { SEARCH, DOCUMENTS, SUBJECTS, NEW_FILES, KEEP_UNTIL, COPIES, BETTER_NAMES, OLD_NOTES, PICK_FILES, TRASH, TEXT_INDEX }

@Composable
fun BrowseRoute(readOnly: Boolean, showTextIndex: Boolean, onBack: () -> Unit, onOpen: (Place) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BrowseScreen(state, readOnly, onBack, onOpen, showTextIndex) { NotificationCard() }
}

/** Everything the app can show. A place with nothing in it is left out. */
@Composable
fun BrowseScreen(
    state: HomeUiState,
    readOnly: Boolean,
    onBack: () -> Unit,
    onOpen: (Place) -> Unit,
    /** Debug builds list the text index too. */
    showTextIndex: Boolean = false,
    notificationCard: @Composable () -> Unit = {},
) {
    val groups = state.groups
    val downloads = state.downloads
    DuskSheetScreen(stringResource(R.string.browse_title), onBack) {
        // A list that fills in later would open scrolled to whatever row came first.
        if (state.loading) return@DuskSheetScreen
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp)) {
            fun place(place: Place, title: Int, body: @Composable () -> String) = placeRow(title, body) { onOpen(place) }
            if (!readOnly) item { notificationCard() }
            if (downloads.newCount > 0) {
                place(Place.NEW_FILES, R.string.new_title) { pluralStringResource(R.plurals.home_new_body, downloads.newCount, downloads.newCount) }
            }
            if (downloads.datedCount > 0) place(Place.KEEP_UNTIL, R.string.keeping_title) { datesLine(downloads) }
            place(Place.SEARCH, R.string.browse_search_title) { stringResource(R.string.browse_search_body) }
            if (groups.subjectCount > 0) {
                place(Place.SUBJECTS, R.string.subjects_title) { pluralStringResource(R.plurals.home_subjects_body, groups.subjectCount, groups.subjectCount) }
            }
            place(Place.DOCUMENTS, R.string.documents_title) { stringResource(R.string.home_documents_body) }
            if (groups.copyCount > 0) {
                place(Place.COPIES, R.string.copies_title) {
                    pluralStringResource(R.plurals.home_copies_body, groups.copyCount, groups.copyCount, fileSize(groups.copyBytes))
                }
            }
            if (downloads.betterNameCount > 0) {
                place(Place.BETTER_NAMES, R.string.names_title) {
                    pluralStringResource(R.plurals.home_names_body, downloads.betterNameCount, downloads.betterNameCount)
                }
            }
            if (groups.oldCount > 0) {
                place(Place.OLD_NOTES, R.string.old_title) {
                    pluralStringResource(R.plurals.home_old_body, groups.oldCount, groups.oldCount, fileSize(groups.oldBytes))
                }
            }
            if (!readOnly && state.fileCount > 0) place(Place.PICK_FILES, R.string.home_pick_title) { stringResource(R.string.home_pick_body) }
            place(Place.TRASH, R.string.history_title) { stringResource(R.string.browse_trash_body) }
            if (showTextIndex) place(Place.TEXT_INDEX, R.string.text_index_open) { stringResource(R.string.browse_text_index_body) }
        }
    }
}

@Composable
private fun datesLine(downloads: HomeDownloads): String = when {
    downloads.dueCount > 0 -> pluralStringResource(R.plurals.home_due_body, downloads.dueCount, downloads.dueCount)
    downloads.dueSoonCount > 0 -> pluralStringResource(R.plurals.home_due_soon_body, downloads.dueSoonCount, downloads.dueSoonCount)
    else -> pluralStringResource(R.plurals.home_dated_body, downloads.datedCount, downloads.datedCount)
}

private fun LazyListScope.placeRow(title: Int, body: @Composable () -> String, onClick: () -> Unit) = item(key = title) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 13.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(body(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(horizontal = 24.dp))
}
