package app.tidyfox.extract.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.extract.DocumentIndexer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Reads pending files in the background. If Android stops it (the 10-minute
 * limit, low battery), the file in hand goes back to the queue and the next
 * run carries on from there.
 */
@HiltWorker
internal class IndexWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val indexer: DocumentIndexer,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        indexer.indexPending(shouldStop = { isStopped })
        return Result.success()
    }
}
