package app.tidyfox.extract.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.core.db.TextIndex
import app.tidyfox.extract.DocumentIndexer
import app.tidyfox.extract.DocumentLabeler
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Reads pending files in the background, queues OCR for any scans found,
 * then labels the library (titles and key phrases) if anything new was read.
 * If Android stops it (the 10-minute limit, low battery, heat), the file in
 * hand goes back to the queue and the next run carries on from there;
 * labelling simply runs again.
 */
@HiltWorker
internal class IndexWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val indexer: DocumentIndexer,
    private val labeler: DocumentLabeler,
    private val textIndex: TextIndex,
    private val scheduler: IndexScheduler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        indexer.indexPending(shouldStop = { isStopped })
        // Before labelling: if Android stops this job mid-label (heat, its
        // time limit), the scans must not wait for a run that finishes.
        if (textIndex.needingOcrCount() > 0) scheduler.readScansWhenCharging()
        if (!isStopped) labeler.labelIfNeeded(shouldStop = { isStopped })
        return Result.success()
    }
}
