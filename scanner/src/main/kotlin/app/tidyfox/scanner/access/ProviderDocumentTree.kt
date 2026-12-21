package app.tidyfox.scanner.access

import android.content.Context
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.net.toUri
import app.tidyfox.scanner.DocumentTree
import app.tidyfox.scanner.PickedFolder
import app.tidyfox.scanner.TreeNode

/** Reads a picked folder through its documents provider. */
internal class ProviderDocumentTree(private val context: Context) : DocumentTree {

    override fun children(folder: PickedFolder, parentDocumentId: String): List<TreeNode> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(folder.treeUri.toUri(), parentDocumentId)
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
        val cursor = context.contentResolver.query(uri, projection, null, null, null) ?: return emptyList()
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        TreeNode(
                            documentId = it.getString(0),
                            name = it.getString(1) ?: continue,
                            isDirectory = it.getString(2) == Document.MIME_TYPE_DIR,
                            sizeBytes = if (it.isNull(3)) 0 else it.getLong(3),
                            lastModifiedMillis = if (it.isNull(4)) 0 else it.getLong(4),
                        ),
                    )
                }
            }
        }
    }

    override fun documentUri(folder: PickedFolder, documentId: String): String =
        DocumentsContract.buildDocumentUriUsingTree(folder.treeUri.toUri(), documentId).toString()
}
