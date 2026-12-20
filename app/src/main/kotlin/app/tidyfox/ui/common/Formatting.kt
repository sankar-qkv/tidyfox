package app.tidyfox.ui.common

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.tidyfox.R

/**
 * A file size such as "3.4 GB", formatted by Android itself so it uses the
 * same units and rounding as the Storage page in Settings.
 */
@Composable
fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** A MediaStore relative path ("DCIM/Camera/") shown as a folder ("DCIM/Camera"). */
@Composable
fun folderLabel(relativePath: String): String =
    relativePath.trim().trim('/').ifEmpty { stringResource(R.string.folder_root) }
