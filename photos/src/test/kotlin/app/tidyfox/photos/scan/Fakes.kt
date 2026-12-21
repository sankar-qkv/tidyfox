package app.tidyfox.photos.scan

import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaItem
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * A pretend MediaStore. Every add, edit or trash bumps the volume's
 * generation and stamps the row with it, like the real one.
 */
internal class FakeMediaSource : MediaSource {

    private class Volume(var version: String) {
        var generation = 0L
        val rows = sortedMapOf<Long, Pair<MediaItem, Long>>() // id -> (item, generationModified)
    }

    private val volumes = linkedMapOf<String, Volume>()

    /** Pages handed out by [readPages], to check paging. */
    val pagesRead = mutableListOf<List<Long>>()

    fun addVolume(name: String, version: String = "v1") {
        volumes[name] = Volume(version)
    }

    fun removeVolume(name: String) {
        volumes.remove(name)
    }

    fun put(volumeName: String, item: MediaItem) {
        val volume = volumes.getValue(volumeName)
        volume.generation++
        volume.rows[item.id] = item to volume.generation
    }

    /** MediaStore does not bump the generation on delete; the row just disappears. */
    fun delete(volumeName: String, id: Long) {
        volumes.getValue(volumeName).rows.remove(id)
    }

    fun resetMediaStore(volumeName: String, newVersion: String) {
        val volume = volumes.getValue(volumeName)
        volume.version = newVersion
        volume.generation = 0
        val items = volume.rows.values.map { it.first }
        volume.rows.clear()
        items.forEach { put(volumeName, it) }
    }

    override suspend fun volumeNames(): Set<String> = volumes.keys.toSet()

    override suspend fun version(volumeName: String): String = volumes.getValue(volumeName).version

    override suspend fun generation(volumeName: String): Long = volumes.getValue(volumeName).generation

    override suspend fun readPages(
        volumeName: String,
        afterGeneration: Long?,
        pageSize: Int,
        onPage: suspend (List<MediaItem>) -> Unit,
    ) {
        val matching = volumes.getValue(volumeName).rows.values
            .filter { (_, generation) -> afterGeneration == null || generation > afterGeneration }
            .map { it.first }
        matching.chunked(pageSize).forEach { page ->
            pagesRead += page.map { it.id }
            onPage(page)
        }
    }
}

/** A [MediaIndex] backed by maps; the Room version is tested in :core:db. */
internal class InMemoryMediaIndex : MediaIndex {

    val items = linkedMapOf<Long, MediaItem>()
    val states = linkedMapOf<String, ScanState>()

    override suspend fun allIds(): Set<Long> = items.keys.toSet()

    override suspend fun count(): Int = items.size

    override suspend fun find(id: Long): MediaItem? = items[id]

    override suspend fun scanState(volumeName: String): ScanState? = states[volumeName]

    override suspend fun applyScan(
        upserts: List<MediaItem>,
        removedIds: Collection<Long>,
        newStates: Collection<ScanState>,
    ) {
        upserts.forEach { items[it.id] = it }
        removedIds.forEach { items.remove(it) }
        newStates.forEach { states[it.volumeName] = it }
    }

    override fun observeBucketTotals(): Flow<List<BucketTotal>> = emptyFlow()

    override fun observeTypeTotals(): Flow<List<TypeTotal>> = emptyFlow()

    override fun observeLargest(limit: Int): Flow<List<MediaItem>> = emptyFlow()

    override suspend fun findAll(ids: Collection<Long>): List<MediaItem> = ids.mapNotNull { items[it] }

    override suspend fun setTrashed(ids: Collection<Long>, trashed: Boolean) {
        ids.forEach { id -> items[id]?.let { items[id] = it.copy(isTrashed = trashed) } }
    }

    override fun observeLibrary(): Flow<List<MediaItem>> = emptyFlow()
}

/** A clock that only moves when the test says so. */
internal class MutableClock(var now: Instant = Instant.parse("2026-12-20T09:00:00Z")) : Clock() {
    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    fun advance(duration: Duration) {
        now += duration
    }
}

internal fun testMedia(id: Long, sizeBytes: Long = 1_000, displayName: String = "IMG_$id.jpg") = MediaItem(
    id = id,
    uri = "content://media/external_primary/images/media/$id",
    relativePath = "DCIM/Camera/",
    displayName = displayName,
    mimeType = "image/jpeg",
    sizeBytes = sizeBytes,
    dateAdded = Instant.parse("2026-06-01T10:00:00Z"),
    dateModified = Instant.parse("2026-06-01T10:00:00Z"),
    dateTaken = Instant.parse("2026-06-01T09:59:58Z"),
    width = 4000,
    height = 3000,
    bucket = Bucket.CAMERA,
    isFavorite = false,
    isTrashed = false,
)
