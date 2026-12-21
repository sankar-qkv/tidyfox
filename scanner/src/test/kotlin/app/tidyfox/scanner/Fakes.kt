package app.tidyfox.scanner

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.IndexedStamp
import app.tidyfox.core.db.ScanChanges
import app.tidyfox.core.model.file.Extractable
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.scanner.access.FileAccessChecker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.File

internal class InMemoryFileIndex : FileIndex {
    val files = MutableStateFlow<Map<Long, FileItem>>(emptyMap())
    private var nextId = 1L
    var scansApplied = 0

    fun add(stamp: FileStamp, trashed: Boolean = false): Long {
        val id = nextId++
        files.value += id to stamp.toItem(id).copy(isTrashed = trashed)
        return id
    }

    private fun live() = files.value.values.filter { !it.isTrashed && !it.isArchived }

    override suspend fun liveStamps(prefix: String) =
        live().filter { it.path.startsWith(prefix) }.map { IndexedStamp(it.id, it.path, it.sizeBytes, it.dateModified) }

    override suspend fun applyScan(changes: ScanChanges) {
        if (changes.isEmpty) return
        scansApplied++
        var map = files.value - changes.removedIds.toSet()
        changes.changed.forEach { (id, stamp) ->
            map = map + (id to map.getValue(id).copy(sizeBytes = stamp.sizeBytes, dateModified = stamp.dateModified))
        }
        changes.added.forEach { stamp -> val id = nextId++; map = map + (id to stamp.toItem(id)) }
        files.value = map
    }

    override suspend fun findAll(ids: Collection<Long>) = ids.mapNotNull { files.value[it] }
    override suspend fun findByPath(path: String) = files.value.values.firstOrNull { it.path == path }

    override suspend fun relocate(id: Long, path: String, name: String, folder: String, trashed: Boolean, archived: Boolean) {
        files.value += id to files.value.getValue(id).copy(path = path, name = name, ext = extensionOf(name), folder = folder, isTrashed = trashed, isArchived = archived)
    }

    override fun observeKindTotals(): Flow<List<KindTotal>> = files.map { map ->
        map.values.groupBy { FileKind.of(it.ext) }.map { (k, v) -> KindTotal(k, v.size, v.sumOf { it.sizeBytes }) }
    }

    override fun observeLargest(limit: Int) = files.map { it.values.sortedByDescending { f -> f.sizeBytes }.take(limit) }
    override fun observeLive() = files.map { live() }

    val paths: Set<String> get() = files.value.values.map { it.path }.toSet()

    private fun FileStamp.toItem(id: Long) = FileItem(
        id = id, path = path, name = name, ext = ext, folder = folder, sizeBytes = sizeBytes,
        dateModified = dateModified, indexStatus = Extractable.initialStatus(ext),
    )
}

internal class FakeRoots(var mounted: List<File>) : StorageRoots {
    override fun volumes() = mounted
}

internal class FakeAccess(var access: FileAccess, var folders: List<PickedFolder> = emptyList()) : FileAccessChecker {
    override fun current() = access
    override fun pickedFolders() = folders
    override fun addPickedFolder(treeUri: String) = Unit
    override fun removePickedFolder(treeUri: String) = Unit
}

/** A picked folder backed by a map of document id to children. */
internal class MapDocumentTree(private val children: Map<String, List<TreeNode>>) : DocumentTree {
    override fun children(folder: PickedFolder, parentDocumentId: String) = children[parentDocumentId].orEmpty()
    override fun documentUri(folder: PickedFolder, documentId: String) = folder.documentPrefix + documentId
}

/** Writes [content] to [relative] under [root] with a fixed modified time, creating folders. */
internal fun File.write(relative: String, content: String = "x", modifiedSeconds: Long = 1_700_000_000L): File =
    resolve(relative).apply {
        parentFile!!.mkdirs()
        writeText(content)
        setLastModified(modifiedSeconds * 1000)
    }
