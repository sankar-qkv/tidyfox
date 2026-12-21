package app.tidyfox.scanner

import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.extensionOf

/** A folder the user granted through the system folder picker. */
data class PickedFolder(
    /** The tree URI Android returned, e.g. `content://com.android.externalstorage.documents/tree/primary%3ADocuments`. */
    val treeUri: String,
    val rootDocumentId: String,
    val name: String,
) {
    /** Every file in this folder has a document URI starting with this. */
    val documentPrefix: String get() = "$treeUri/document/"
}

/** One child of a folder, as the documents provider reports it. */
internal data class TreeNode(
    val documentId: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
)

/** Reads a picked folder's children; backed by the documents provider on a phone and by a map in tests. */
internal interface DocumentTree {
    fun children(folder: PickedFolder, parentDocumentId: String): List<TreeNode>

    fun documentUri(folder: PickedFolder, documentId: String): String
}

/**
 * Lists every file under a picked folder, with the same hidden-file rule as
 * [FileWalker]. Paths are document URIs; folders are shown as
 * "<picked folder>/<sub folder>".
 */
internal class PickedFolderWalker(private val tree: DocumentTree) {

    fun walk(folder: PickedFolder, isCancelled: () -> Boolean = { false }): List<FileStamp> {
        val found = ArrayList<FileStamp>()
        val pending = ArrayDeque(listOf(folder.rootDocumentId to folder.name))
        while (pending.isNotEmpty() && !isCancelled()) {
            val (documentId, displayFolder) = pending.removeFirst()
            for (node in tree.children(folder, documentId)) {
                if (node.name.startsWith(".")) continue
                if (node.isDirectory) {
                    pending += node.documentId to "$displayFolder/${node.name}"
                } else {
                    found += FileStamp(
                        path = tree.documentUri(folder, node.documentId),
                        name = node.name,
                        ext = extensionOf(node.name),
                        folder = displayFolder,
                        sizeBytes = node.sizeBytes,
                        dateModified = wholeSeconds(node.lastModifiedMillis),
                    )
                }
            }
        }
        return found
    }
}
