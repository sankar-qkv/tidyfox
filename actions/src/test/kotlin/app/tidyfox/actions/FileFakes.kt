package app.tidyfox.actions

import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.IndexedStamp
import app.tidyfox.core.db.ScanChanges
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.core.model.file.extensionOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import java.io.File
import java.time.Instant

internal class FakeRoots(private val volumes: List<File>) : StorageRoots {
    override fun volumes() = volumes
}

internal class InMemoryFileIndex : FileIndex {
    val files = MutableStateFlow<Map<Long, FileItem>>(emptyMap())

    fun put(file: FileItem) {
        files.value += file.id to file
    }

    operator fun get(id: Long): FileItem = files.value.getValue(id)

    override suspend fun liveStamps(prefix: String) = files.value.values
        .filter { !it.isTrashed && !it.isArchived && it.path.startsWith(prefix) }
        .map { IndexedStamp(it.id, it.path, it.sizeBytes, it.dateModified) }

    override suspend fun applyScan(changes: ScanChanges) = Unit
    override suspend fun findAll(ids: Collection<Long>) = ids.mapNotNull { files.value[it] }
    override suspend fun findByPath(path: String) = files.value.values.firstOrNull { it.path == path }

    override suspend fun relocate(id: Long, path: String, name: String, folder: String, trashed: Boolean, archived: Boolean) {
        files.value += id to get(id).copy(path = path, name = name, ext = extensionOf(name), folder = folder, isTrashed = trashed, isArchived = archived)
    }

    override fun observeKindTotals(): Flow<List<KindTotal>> = emptyFlow()
    override fun observeLargest(limit: Int): Flow<List<FileItem>> = emptyFlow()
    override fun observeLive(): Flow<List<FileItem>> = files.map { it.values.toList() }
}

/** A file in the index, for rules tests that never touch the disk. */
internal fun fileItem(
    id: Long,
    path: String = "/storage/emulated/0/Documents/f$id.pdf",
    sizeBytes: Long = 100,
    isFavorite: Boolean = false,
    isTrashed: Boolean = false,
    isArchived: Boolean = false,
) = FileItem(
    id = id,
    path = path,
    name = path.substringAfterLast('/'),
    ext = extensionOf(path),
    folder = "Documents",
    sizeBytes = sizeBytes,
    dateModified = Instant.parse("2024-11-02T10:15:30Z"),
    indexStatus = IndexStatus.PENDING,
    isFavorite = isFavorite,
    isTrashed = isTrashed,
    isArchived = isArchived,
)

/** Records what the media index was told. */
internal class RecordingNotifier : MediaScanNotifier {
    val paths = mutableListOf<String>()
    override fun changed(paths: List<String>) {
        this.paths += paths
    }
}

/** Writes a real zip, then damages it, so verification must fail. */
internal class CorruptingArchiver(private val real: Archiver = ZipArchiver()) : Archiver by real {
    override fun write(zip: File, entries: List<ArchiveEntry>): List<String> {
        val hashes = real.write(zip, entries)
        val bytes = zip.readBytes()
        bytes[bytes.size / 3] = (bytes[bytes.size / 3].toInt() xor 0xFF).toByte()
        zip.writeBytes(bytes)
        return hashes
    }
}
