package app.tidyfox.photos.scan

import java.time.Duration

enum class ScanMode {
    /** Read every file and removed index rows for files that are gone. */
    FULL,

    /** Read only files changed since the last scan. Deletions wait for the next full scan. */
    INCREMENTAL,
}

data class ScanResult(
    val mode: ScanMode,
    /** Files added or updated in the index. */
    val filesUpdated: Int,
    /** Index rows removed because the file no longer exists (full scans only). */
    val filesRemoved: Int,
    val duration: Duration,
)
