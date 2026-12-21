package app.tidyfox.scanner.access

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.tidyfox.scanner.PickedFolder

/** How much of shared storage Tidyfox can see. */
enum class FileAccess {
    /** All-files access: every file, and actions can change them. */
    ALL_FILES,

    /** Only folders picked through the system folder picker; read-only in v1.0. */
    PICKED_FOLDERS,

    /** Nothing yet: the onboarding screen asks. */
    NONE,
}

/** Reports what Tidyfox may read, and remembers folders the user picks. */
interface FileAccessChecker {

    fun current(): FileAccess

    /** Folders granted through the folder picker that still have read permission. */
    fun pickedFolders(): List<PickedFolder>

    /** Keeps read access to a folder the picker returned, across restarts. Read only, never write. */
    fun addPickedFolder(treeUri: String)

    fun removePickedFolder(treeUri: String)
}

internal class AndroidFileAccessChecker(private val context: Context) : FileAccessChecker {

    override fun current(): FileAccess = when {
        Environment.isExternalStorageManager() -> FileAccess.ALL_FILES
        pickedFolders().isNotEmpty() -> FileAccess.PICKED_FOLDERS
        else -> FileAccess.NONE
    }

    override fun pickedFolders(): List<PickedFolder> = context.contentResolver.persistedUriPermissions
        .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
        .map { permission ->
            val rootId = DocumentsContract.getTreeDocumentId(permission.uri)
            PickedFolder(permission.uri.toString(), rootId, folderName(rootId))
        }

    override fun addPickedFolder(treeUri: String) {
        context.contentResolver.takePersistableUriPermission(treeUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    override fun removePickedFolder(treeUri: String) {
        context.contentResolver.releasePersistableUriPermission(treeUri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** "primary:Documents/Sem 1" becomes "Sem 1"; a whole volume ("primary:") becomes "Internal storage". */
    private fun folderName(rootDocumentId: String): String =
        Uri.decode(rootDocumentId).substringAfter(':').trimEnd('/').substringAfterLast('/').ifEmpty { "Internal storage" }
}
