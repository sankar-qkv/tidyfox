package app.tidyfox.extract.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.core.db.TextIndex
import app.tidyfox.extract.ContentHasher
import app.tidyfox.extract.DocumentIndexer
import app.tidyfox.extract.DocumentLabeler
import app.tidyfox.index.LibraryGrouper
import app.tidyfox.index.work.VectorScheduler
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Reads pending files in the background, queues OCR for any scans found (or
 * else the vectors search needs),
 * then labels the library (titles and key phrases) and groups it (subjects
 * and copies) if anything changed.
 * If Android stops it (the 10-minute limit, low battery, heat), the file in
 * hand goes back to the queue and the next run carries on from there;
 * labelling and grouping simply run again.
 */
@HiltWorker
internal class IndexWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val indexer: DocumentIndexer,
    private val labeler: DocumentLabeler,
    private val textIndex: TextIndex,
    private val hasher: ContentHasher,
    private val grouper: LibraryGrouper,
    private val scheduler: IndexScheduler,
    private val vectorScheduler: VectorScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        indexer.indexPending(shouldStop = { isStopped })
        // Before labelling: if Android stops this job mid-label (heat, its
        // time limit), the scans must not wait for a run that finishes.
        // The OCR job queues the vectors itself, so the two heavy jobs never run at once.
        if (textIndex.needingOcrCount() > 0) scheduler.readScansWhenCharging() else vectorScheduler.prepareWhenCharging()
        if (!isStopped) labeler.labelIfNeeded(shouldStop = { isStopped })
        if (!isStopped) hasher.hashSizeTwins(shouldStop = { isStopped })
        if (!isStopped) grouper.groupIfNeeded(shouldStop = { isStopped })
        return Result.success()
    }
}
