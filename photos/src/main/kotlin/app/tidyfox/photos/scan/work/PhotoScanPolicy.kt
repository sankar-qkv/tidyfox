package app.tidyfox.photos.scan.work

import app.tidyfox.photos.scan.access.MediaAccess

/** Decides, before each background scan, whether it may run and whether it must be full. */
internal object PhotoScanPolicy {

    /** Without access MediaStore returns nothing, and a full scan would empty the index. */
    fun shouldScan(access: MediaAccess): Boolean = access != MediaAccess.DENIED

    /**
     * An incremental scan only reads rows changed since the last scan, so it
     * misses anything that should look different without the file changing:
     *
     * - files that became visible because access widened (limited -> full);
     * - under limited access, older photos the user adds to the selection;
     * - files whose bucket changed because the classification rules changed.
     *
     * Each of these forces a full scan, as does an explicit request.
     */
    fun mustBeFull(
        requested: Boolean,
        access: MediaAccess,
        lastScanAccess: MediaAccess?,
        rulesVersion: Int,
        lastScanRulesVersion: Int?,
    ): Boolean =
        requested ||
            access == MediaAccess.PARTIAL ||
            access != lastScanAccess ||
            rulesVersion != lastScanRulesVersion
}
