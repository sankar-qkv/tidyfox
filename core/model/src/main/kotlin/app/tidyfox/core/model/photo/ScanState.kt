package app.tidyfox.core.model.photo

import java.time.Instant

/**
 * Where the last scan of one storage volume stopped, so the next scan only
 * reads what changed.
 *
 * MediaStore numbers every change with a generation. Generations restart
 * when MediaStore's version string changes (for example after a factory
 * reset or a database rebuild), so a different [mediaStoreVersion] means
 * the stored generation is meaningless and a full scan is needed.
 */
data class ScanState(
    /** MediaStore volume name, e.g. "external_primary". */
    val volumeName: String,
    /** MediaStore.getVersion() at the time of the scan. */
    val mediaStoreVersion: String,
    /** Highest MediaStore generation already copied into the index. */
    val lastGeneration: Long,
    /** When the last full scan (with deletion check) finished. */
    val lastFullScanAt: Instant,
)
