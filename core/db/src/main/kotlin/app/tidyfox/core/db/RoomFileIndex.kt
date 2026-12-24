package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.file.FileEntity
import app.tidyfox.core.model.file.Extractable
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.core.model.file.extensionOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class RoomFileIndex(private val db: TidyfoxDatabase) : FileIndex {

    private val dao = db.fileDao()
    private val textDao = db.textDao()
    private val groupDao = db.groupDao()

    override suspend fun liveStamps(prefix: String): List<IndexedStamp> = dao.liveStamps(prefix).map {
        IndexedStamp(it.id, it.path, it.sizeBytes, Instant.ofEpochMilli(it.dateModified))
    }

    override suspend fun applyScan(changes: ScanChanges) {
        if (changes.isEmpty) return
        db.withTransaction {
            changes.removedIds.chunked(SQL_CHUNK).forEach { dao.delete(it) }
            // A changed file's old text no longer describes it; it is read again from scratch.
            changes.changed.map { it.id }.chunked(SQL_CHUNK).forEach { ids ->
                textDao.deleteChunks(ids)
                textDao.deleteDocs(ids)
                groupDao.deleteCopyGroupsOf(ids)
            }
            changes.changed.forEach { (id, stamp) ->
                dao.markChanged(id, stamp.sizeBytes, stamp.dateModified.toEpochMilli(), Extractable.initialStatus(stamp.ext))
            }
            changes.added.chunked(SQL_CHUNK).forEach { batch -> dao.insert(batch.map { it.toNewEntity() }) }
        }
    }

    override suspend fun findAll(ids: Collection<Long>): List<FileItem> =
        ids.distinct().chunked(SQL_CHUNK).flatMap { dao.findByIds(it) }.map { it.toModel() }

    override suspend fun findByPath(path: String): FileItem? = dao.findByPath(path)?.toModel()

    override suspend fun relocate(id: Long, path: String, name: String, folder: String, trashed: Boolean, archived: Boolean) {
        db.withTransaction {
            dao.deleteOtherAt(path, id)
            dao.relocate(id, path, name, extensionOf(name), folder, trashed, archived)
        }
    }

    override fun observeKindTotals(): Flow<List<KindTotal>> = dao.observeExtTotals().map { rows ->
        rows.groupBy { FileKind.of(it.ext) }.map { (kind, group) ->
            KindTotal(kind, group.sumOf { it.fileCount }, group.sumOf { it.totalBytes })
        }.sortedBy { it.kind.ordinal }
    }

    override fun observeLargest(limit: Int): Flow<List<FileItem>> =
        dao.observeLargest(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeLive(): Flow<List<FileItem>> = dao.observeLive().map { rows -> rows.map { it.toModel() } }

    private companion object {
        /** Stays under SQLite's 999 bound-parameter limit on older Android versions. */
        const val SQL_CHUNK = 900
    }
}

private fun FileStamp.toNewEntity() = FileEntity(
    id = 0,
    path = path,
    name = name,
    ext = ext,
    folder = folder,
    sizeBytes = sizeBytes,
    dateModified = dateModified.toEpochMilli(),
    contentHash = null,
    indexStatus = Extractable.initialStatus(ext),
    isFavorite = false,
    isArchived = false,
    isTrashed = false,
)

internal fun FileEntity.toModel() = FileItem(
    id = id,
    path = path,
    name = name,
    ext = ext,
    folder = folder,
    sizeBytes = sizeBytes,
    dateModified = Instant.ofEpochMilli(dateModified),
    contentHash = contentHash,
    indexStatus = indexStatus,
    isFavorite = isFavorite,
    isArchived = isArchived,
    isTrashed = isTrashed,
)
