package app.tidyfox.photos.scan

import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.core.model.photo.ScanState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration

/**
 * Keeps the [MediaIndex] in sync with MediaStore. Read-only: it never
 * changes a file on the phone.
 *
 * A scan is FULL when any volume has no saved state, MediaStore's version
 * changed, the generation went backwards, the last full scan is older than
 * [FULL_SCAN_INTERVAL], or the caller forces it. Otherwise it is
 * INCREMENTAL and reads only rows whose generation is newer than the saved
 * one. MediaStore keeps no record of deletions, so only full scans remove
 * rows for files that are gone; the daily full scan bounds how long a
 * deleted file can linger in the index.
 */
class MediaScanner internal constructor(
    private val source: MediaSource,
    private val index: MediaIndex,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
) {
    private val mutex = Mutex()

    /** Runs one scan. Concurrent calls wait for each other instead of overlapping. */
    suspend fun scan(forceFull: Boolean = false): ScanResult = mutex.withLock {
        withContext(ioDispatcher) { runScan(forceFull) }
    }

    private suspend fun runScan(forceFull: Boolean): ScanResult {
        val startedAt = clock.instant()

        // Read each volume's generation BEFORE its rows: anything that changes
        // while we read gets a higher generation and is picked up next time.
        val snapshots = source.volumeNames().associateWith { volume ->
            VolumeSnapshot(version = source.version(volume), generation = source.generation(volume))
        }
        val savedStates = snapshots.keys.associateWith { index.scanState(it) }

        val needsFull = forceFull || snapshots.any { (volume, snapshot) ->
            val saved = savedStates[volume]
            saved == null ||
                saved.mediaStoreVersion != snapshot.version ||
                snapshot.generation < saved.lastGeneration ||
                Duration.between(saved.lastFullScanAt, startedAt) >= FULL_SCAN_INTERVAL
        }

        var updated = 0
        val seenIds = HashSet<Long>()
        for (volume in snapshots.keys) {
            val afterGeneration = if (needsFull) null else savedStates.getValue(volume)!!.lastGeneration
            source.readPages(volume, afterGeneration, pageSize) { page ->
                index.applyScan(upserts = page)
                updated += page.size
                if (needsFull) page.mapTo(seenIds) { it.id }
            }
        }

        val removedIds = if (needsFull) index.allIds() - seenIds else emptySet()
        val newStates = snapshots.map { (volume, snapshot) ->
            ScanState(
                volumeName = volume,
                mediaStoreVersion = snapshot.version,
                lastGeneration = snapshot.generation,
                lastFullScanAt = if (needsFull) startedAt else savedStates.getValue(volume)!!.lastFullScanAt,
            )
        }
        // Removals and progress commit together, after every page is stored.
        index.applyScan(upserts = emptyList(), removedIds = removedIds, newStates = newStates)

        return ScanResult(
            mode = if (needsFull) ScanMode.FULL else ScanMode.INCREMENTAL,
            filesUpdated = updated,
            filesRemoved = removedIds.size,
            duration = Duration.between(startedAt, clock.instant()),
        )
    }

    private data class VolumeSnapshot(val version: String, val generation: Long)

    companion object {
        val FULL_SCAN_INTERVAL: Duration = Duration.ofHours(24)
        internal const val DEFAULT_PAGE_SIZE = 500
    }
}
