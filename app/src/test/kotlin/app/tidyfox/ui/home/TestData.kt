package app.tidyfox.ui.home

import app.tidyfox.core.db.MediaIndex
import app.tidyfox.core.model.Bucket
import app.tidyfox.core.model.BucketTotal
import app.tidyfox.core.model.MediaItem
import app.tidyfox.core.model.ScanState
import app.tidyfox.core.model.TypeTotal
import app.tidyfox.scanner.work.ScanScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant

internal fun testFile(
    id: Long,
    sizeBytes: Long,
    name: String = "IMG_$id.jpg",
    mimeType: String = "image/jpeg",
    relativePath: String = "DCIM/Camera/",
    bucket: Bucket = Bucket.CAMERA,
) = MediaItem(
    id = id,
    uri = "content://media/external_primary/images/media/$id",
    relativePath = relativePath,
    displayName = name,
    mimeType = mimeType,
    sizeBytes = sizeBytes,
    dateAdded = Instant.EPOCH,
    dateModified = Instant.EPOCH,
    dateTaken = null,
    width = null,
    height = null,
    bucket = bucket,
    isFavorite = false,
    isTrashed = false,
)

/** A MediaIndex whose live queries the test drives directly. */
internal class FakeMediaIndex : MediaIndex {
    val bucketTotals = MutableStateFlow<List<BucketTotal>>(emptyList())
    val typeTotals = MutableStateFlow<List<TypeTotal>>(emptyList())
    val largest = MutableStateFlow<List<MediaItem>>(emptyList())
    var lastLargestLimit: Int? = null

    override suspend fun allIds(): Set<Long> = emptySet()
    override suspend fun count(): Int = 0
    override suspend fun find(id: Long): MediaItem? = null
    override suspend fun scanState(volumeName: String): ScanState? = null
    override suspend fun applyScan(upserts: List<MediaItem>, removedIds: Collection<Long>, newStates: Collection<ScanState>) = Unit
    override fun observeBucketTotals(): Flow<List<BucketTotal>> = bucketTotals
    override fun observeTypeTotals(): Flow<List<TypeTotal>> = typeTotals
    override fun observeLargest(limit: Int): Flow<List<MediaItem>> {
        lastLargestLimit = limit
        return largest
    }

    val library = MutableStateFlow<List<MediaItem>>(emptyList())
    override suspend fun findAll(ids: Collection<Long>): List<MediaItem> = library.value.filter { it.id in ids }
    override suspend fun setTrashed(ids: Collection<Long>, trashed: Boolean) = Unit
    override fun observeLibrary(): Flow<List<MediaItem>> = library
}

internal class FakeScanScheduler : ScanScheduler {
    val scanning = MutableStateFlow(false)
    override val isScanning: Flow<Boolean> = scanning
    override fun scanNow(forceFull: Boolean) = Unit
}
