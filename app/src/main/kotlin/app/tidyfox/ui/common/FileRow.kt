package app.tidyfox.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tidyfox.R
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.ui.dusk.SheetEdge

/**
 * One file: name, size and when it was last modified, or [detail] instead. With
 * [checked] set, the whole row is a checkbox.
 */
@Composable
fun FileRow(
    file: FileItem,
    modifier: Modifier = Modifier,
    detail: String? = null,
    checked: Boolean? = null,
    onCheckedChange: (Boolean) -> Unit = {},
) {
    val rowModifier = if (checked != null) {
        modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
    } else {
        modifier
    }
    Row(rowModifier.fillMaxWidth().padding(horizontal = SheetEdge, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        if (checked != null) {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                detail ?: stringResource(R.string.file_row_detail, monthYear(file.dateModified, LocalLocale.current.platformLocale)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(fileSize(file.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
