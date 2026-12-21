package app.tidyfox.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.tidyfox.core.model.file.FileItem
import java.io.File

/**
 * Hands a file to other apps. Tidyfox does not show documents itself;
 * reading them is the viewer app's job.
 */
object FileIntents {

    /**
     * Opens [file] in the user's viewer app, read-only. Returns false when no
     * app on the phone can open this type.
     */
    fun open(context: Context, file: FileItem): Boolean {
        val uri = if (file.isPickedFolderFile) {
            Uri.parse(file.path)
        } else {
            FileProvider.getUriForFile(context, context.packageName + FILE_PROVIDER_SUFFIX, File(file.path))
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType(file.ext))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return start(context, intent)
    }

    /**
     * Opens the file's folder in Android's Files app. Returns false when that
     * is not possible (a picked-folder file, or no app answers), so the
     * caller can show the folder's name instead.
     */
    fun showFolder(context: Context, file: FileItem): Boolean {
        val documentId = folderDocumentId(file.path) ?: return false
        val uri = DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, documentId)
        return start(context, Intent(Intent.ACTION_VIEW).setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)) ||
            start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    /**
     * The storage provider's id for the folder holding [path]:
     * "primary:Documents/Sem 3" on the phone's own storage,
     * "1A2B-3C4D:Notes" on a memory card. Null for picked-folder files.
     */
    internal fun folderDocumentId(path: String, primaryRoot: String = primaryRoot()): String? {
        if (path.startsWith(FileItem.CONTENT_SCHEME)) return null
        val folder = path.substringBeforeLast('/', missingDelimiterValue = "")
        val root = primaryRoot.trimEnd('/')
        return when {
            folder == root -> "primary:"
            folder.startsWith("$root/") -> "primary:" + folder.removePrefix("$root/")
            folder.startsWith(STORAGE) -> {
                val rest = folder.removePrefix(STORAGE)
                val volume = rest.substringBefore('/')
                if (volume.isEmpty() || volume == "emulated" || volume == "self") null else "$volume:" + rest.substringAfter('/', "")
            }
            else -> null
        }
    }

    internal fun mimeType(ext: String): String = when (ext.lowercase()) {
        "pdf" -> "application/pdf"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        // Few apps register text/markdown; every text viewer opens it as plain text.
        "txt", "md", "markdown" -> "text/plain"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase()) ?: "*/*"
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    @Suppress("DEPRECATION") // Only for its path; files are read through it, never through MediaStore columns.
    private fun primaryRoot(): String = Environment.getExternalStorageDirectory().path

    const val FILE_PROVIDER_SUFFIX = ".files"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val STORAGE = "/storage/"
}
