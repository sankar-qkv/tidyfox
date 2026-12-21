package app.tidyfox.actions

import app.tidyfox.core.common.withSlashes
import java.io.File

/**
 * Where trashed files live: `Tidyfox/.trash/` at the root of the storage
 * volume the file is on, so trashing is an instant rename and never a copy.
 * It is in shared storage, so it survives an uninstall; app-private storage
 * would not. Each batch has its own folder, and each file a numbered
 * subfolder, so names never clash and a file keeps its original name:
 *
 *     Tidyfox/.trash/<batch id>/<n>/<original name>
 *
 * The leading dot keeps it out of galleries and out of Tidyfox's own scans.
 * File managers hide it by default; "Show hidden files" reveals it.
 */
internal object TrashFolder {
    const val RELATIVE = "Tidyfox/.trash"

    fun root(volume: File): File = File(volume, RELATIVE)

    fun batch(volume: File, batchId: String): File = File(root(volume), batchId)

    fun entry(volume: File, batchId: String, index: Int, name: String): File =
        File(File(batch(volume, batchId), index.toString()), name)

    /** Where a zip is written and verified before it moves to its real place. */
    fun pendingZip(volume: File, batchId: String): File = File(batch(volume, batchId), "archive.partial")

    /** Where an archive's zip goes when the archive is undone. */
    fun undoneZip(volume: File, batchId: String, zipName: String): File =
        File(File(batch(volume, batchId), "archive"), zipName)

    /** True when [path] is inside a trash folder on any volume, or is one. */
    fun contains(path: String): Boolean {
        val normalized = path.withSlashes()
        return normalized.contains("/$RELATIVE/") || normalized.endsWith("/$RELATIVE")
    }
}
