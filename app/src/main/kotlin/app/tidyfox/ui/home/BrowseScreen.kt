package app.tidyfox.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.R
import app.tidyfox.ui.downloads.NotificationCard
import app.tidyfox.ui.dusk.DuskSheetScreen
import java.text.NumberFormat

/** The places the browse list leads to. */
enum class Place { SEARCH, DOCUMENTS, SUBJECTS, NEW_FILES, KEEP_UNTIL, COPIES, BETTER_NAMES, OLD_NOTES, PICK_FILES, TRASH, TEXT_INDEX }

@Composable
fun BrowseRoute(readOnly: Boolean, showTextIndex: Boolean, onBack: () -> Unit, onOpen: (Place) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BrowseScreen(state, readOnly, onBack, onOpen, showTextIndex) { NotificationCard() }
}

/** Everything the app can show, with how much is in it. A place with nothing in it is left out. */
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp)) {
            fun place(place: Place, title: Int, count: Int? = null) = item(key = place) { PlaceRow(title, count) { onOpen(place) } }
            if (!readOnly) item { notificationCard() }
            if (downloads.newCount > 0) place(Place.NEW_FILES, R.string.new_title, downloads.newCount)
            if (downloads.datedCount > 0) place(Place.KEEP_UNTIL, R.string.keeping_title, downloads.datedCount)
            place(Place.SEARCH, R.string.browse_search_title)
            if (groups.subjectCount > 0) place(Place.SUBJECTS, R.string.subjects_title, groups.subjectCount)
            place(Place.DOCUMENTS, R.string.documents_title)
            if (groups.copyCount > 0) place(Place.COPIES, R.string.copies_title, groups.copyCount)
            if (downloads.betterNameCount > 0) place(Place.BETTER_NAMES, R.string.names_title, downloads.betterNameCount)
            if (groups.oldCount > 0) place(Place.OLD_NOTES, R.string.old_title, groups.oldCount)
            if (!readOnly && state.fileCount > 0) place(Place.PICK_FILES, R.string.browse_pick_title)
            place(Place.TRASH, R.string.history_title)
            if (showTextIndex) place(Place.TEXT_INDEX, R.string.text_index_open)
        }
    }
}

@Composable
private fun PlaceRow(title: Int, count: Int?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (count != null) {
            Text(
                NumberFormat.getIntegerInstance(LocalLocale.current.platformLocale).format(count),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
