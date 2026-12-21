package app.tidyfox.scanner

import app.tidyfox.core.db.IndexedStamp
import app.tidyfox.core.db.ScanChanges
import app.tidyfox.core.model.file.FileStamp

/**
 * Compares what a scan found with what the index holds, by path: a path the
 * index lacks is new, a known path with another size or modified time has
 * changed, and an indexed path the scan did not find is gone.
 */
internal fun diff(indexed: List<IndexedStamp>, found: List<FileStamp>): ScanChanges {
    val byPath = indexed.associateBy { it.path }
    val seen = HashSet<String>(found.size * 2)
    val added = ArrayList<FileStamp>()
    val changed = ArrayList<ScanChanges.Changed>()
    for (stamp in found) {
        if (!seen.add(stamp.path)) continue
        val known = byPath[stamp.path]
        when {
            known == null -> added += stamp
            known.sizeBytes != stamp.sizeBytes || known.dateModified != stamp.dateModified ->
                changed += ScanChanges.Changed(known.id, stamp)
        }
    }
    val removed = indexed.filter { it.path !in seen }.map { it.id }
    return ScanChanges(added, changed, removed)
}
