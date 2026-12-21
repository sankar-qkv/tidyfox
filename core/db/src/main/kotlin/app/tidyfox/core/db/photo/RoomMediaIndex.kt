package app.tidyfox.core.db.photo

import app.tidyfox.core.db.TidyfoxDatabase
import androidx.room.withTransaction
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomMediaIndex(private val db: TidyfoxDatabase) : MediaIndex {

    private val mediaDao = db.mediaDao()
    private val scanStateDao = db.scanStateDao()

    override suspend fun allIds(): Set<Long> = mediaDao.allIds().toSet()

    override suspend fun count(): Int = mediaDao.count()

    override suspend fun find(id: Long): MediaItem? = mediaDao.findById(id)?.toModel()

    override suspend fun scanState(volumeName: String): ScanState? =
        scanStateDao.find(volumeName)?.toModel()

    override suspend fun applyScan(
        upserts: List<MediaItem>,
        removedIds: Collection<Long>,
        newStates: Collection<ScanState>,
    ) {
        db.withTransaction {
            if (upserts.isNotEmpty()) {
                mediaDao.upsert(upserts.map { it.toEntity() })
            }
            removedIds.chunked(MediaDao.MAX_BIND_PARAMS).forEach { chunk ->
                mediaDao.deleteByIds(chunk)
            }
            newStates.forEach { scanStateDao.upsert(it.toEntity()) }
        }
    }

    override fun observeBucketTotals(): Flow<List<BucketTotal>> =
        mediaDao.observeBucketTotals().map { rows -> rows.map { it.toModel() } }

    override fun observeTypeTotals(): Flow<List<TypeTotal>> =
        mediaDao.observeTypeTotals().map { rows -> rows.map { it.toModel() } }

    override fun observeLargest(limit: Int): Flow<List<MediaItem>> {
        require(limit > 0) { "limit must be positive, was $limit" }
        return mediaDao.observeLargest(limit).map { rows -> rows.map { it.toModel() } }
    }

    override suspend fun findAll(ids: Collection<Long>): List<MediaItem> =
        ids.distinct().chunked(MediaDao.MAX_BIND_PARAMS).flatMap { chunk ->
            mediaDao.findByIds(chunk).map { it.toModel() }
        }

    override suspend fun setTrashed(ids: Collection<Long>, trashed: Boolean) {
        if (ids.isEmpty()) return
        db.withTransaction {
            ids.distinct().chunked(MediaDao.MAX_BIND_PARAMS).forEach { mediaDao.setTrashed(it, trashed) }
        }
    }

    override fun observeLibrary(): Flow<List<MediaItem>> =
        mediaDao.observeLibrary().map { rows -> rows.map { it.toModel() } }
}
