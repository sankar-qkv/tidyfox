package app.tidyfox.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.tidyfox.R
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.ui.dusk.WideButton

/** "3 files, 40 MB". */
@Composable
fun pickedLine(files: List<FileItem>): String = stringResource(
    R.string.list_two,
    pluralStringResource(R.plurals.file_count, files.size, files.size),
    fileSize(files.sumOf { it.sizeBytes }),
)

/** Takes the ticked files to review, where the user decides. */
@Composable
fun ReviewPickedButton(count: Int, onReview: () -> Unit) {
    WideButton(onReview, Modifier.testTag("review"), enabled = count > 0) { Text(pluralStringResource(R.plurals.command_review, count, count)) }
}
