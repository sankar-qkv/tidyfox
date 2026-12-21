package app.tidyfox.ui.common

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.tidyfox.R
import app.tidyfox.core.model.file.FileKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A file size such as "3.4 GB", formatted by Android itself so it uses the
 * same units and rounding as the Storage page in Settings.
 */
@Composable
fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** A relative folder ("DCIM/Camera/" or "Documents/Sem 1") shown without slashes; the volume root is "Main storage". */
@Composable
fun folderLabel(relativePath: String): String =
    relativePath.trim().trim('/').ifEmpty { stringResource(R.string.folder_root) }

private val monthYearPattern = DateTimeFormatter.ofPattern("MMM yyyy")

/**
 * "Nov 2024". Used only with "Modified" or "not modified since": Android
 * records when a file changed, never when it was opened.
 */
fun monthYear(instant: Instant, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
    monthYearPattern.withLocale(locale).format(instant.atZone(zone))

/** The label for one kind in the overview. */
@Composable
fun kindLabel(kind: FileKind): String = stringResource(
    when (kind) {
        FileKind.PDF -> R.string.kind_pdf
        FileKind.SLIDES -> R.string.kind_slides
        FileKind.DOCUMENT -> R.string.kind_documents
        FileKind.OTHER -> R.string.kind_other
    },
)
