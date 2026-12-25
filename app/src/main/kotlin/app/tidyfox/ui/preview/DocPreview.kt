package app.tidyfox.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tidyfox.R
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.ui.dusk.SheetEdge
import coil3.compose.AsyncImage

/**
 * A document's first page, or a tile with its type when it has no picture
 * (a deck saved without a preview, a text file) or one cannot be drawn.
 */
@Composable
fun DocThumbnailImage(file: FileItem, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    var loaded by remember(file.id) { mutableStateOf(false) }
    // Under a wide slide the box stays plain; the type colour is only for the tile.
    val background = if (loaded) MaterialTheme.colorScheme.surfaceContainerLow else typeColor(file.ext).copy(alpha = 0.14f)
    Box(
        modifier
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            // Shrinks rather than breaking "DOCX" in two when the phone's text is set large.
            BasicText(
                file.ext.uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, color = typeColor(file.ext)),
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize),
                modifier = Modifier.padding(horizontal = 3.dp),
            )
        }
        // Fit the width: a tall page loses only its bottom, a wide slide shows whole.
        AsyncImage(
            model = DocThumbnail(file),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            alignment = Alignment.TopCenter,
            onSuccess = { loaded = true },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** A document as one row: its first page, its [title] and one thing worth knowing about it. */
@Composable
fun DocCard(
    item: IndexedDoc,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = item.doc?.title ?: item.file.name,
    note: String = docFacts(item),
) {
    Row(
        modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = SheetEdge, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DocThumbnailImage(item.file, Modifier.size(DocThumbnailSize))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

val DocThumbnailSize = DpSize(46.dp, 60.dp)

/** Where text under a [DocCard] starts, in line with its title. */
val DocTextStart = SheetEdge + DocThumbnailSize.width + 16.dp

/** "PDF, 12 pages", or just the type while the file has not been read. */
@Composable
fun docFacts(item: IndexedDoc): String {
    val type = item.file.ext.uppercase()
    val pages = item.doc?.pageCount ?: 0
    if (pages == 0) return type
    val plural = if (item.file.ext.lowercase() == "pptx") R.plurals.slide_count else R.plurals.page_count
    return stringResource(R.string.list_two, type, pluralStringResource(plural, pages, pages))
}

@Composable
fun titleSourceLabel(source: TitleSource?): String = stringResource(
    when (source) {
        TitleSource.METADATA -> R.string.title_source_metadata
        TitleSource.LARGEST_TEXT -> R.string.title_source_largest_text
        TitleSource.FIRST_SLIDE -> R.string.title_source_first_slide
        TitleSource.HEADING -> R.string.title_source_heading
        TitleSource.FILE_NAME, null -> R.string.title_source_file_name
    },
)

/** The colours office suites use for these types, so a tile reads at a glance. */
private fun typeColor(ext: String): Color = when (ext.lowercase()) {
    "pdf" -> Color(0xFFC62828)
    "pptx", "ppt" -> Color(0xFFD84315)
    "docx", "doc" -> Color(0xFF1565C0)
    else -> Color(0xFF546E7A)
}
