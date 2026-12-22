package app.tidyfox.extract.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.Duration

/** Starts the indexing job; call [indexNow] after every scan that may have queued files. */
interface IndexScheduler {
    val isIndexing: Flow<Boolean>

    fun indexNow()

    /**
     * The person asked to read now: start a fresh job at once instead of
     * waiting behind one Android has postponed. A file being read is put
     * back in the queue, not lost.
     */
    fun readNow()

    /** Reads scanned pages the next time the phone charges; nothing happens if a run is already queued. */
    fun readScansWhenCharging()
}

internal class WorkManagerIndexScheduler(private val context: Context) : IndexScheduler {

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override val isIndexing: Flow<Boolean>
        get() = workManager.getWorkInfosForUniqueWorkFlow(WORK)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } }
            .distinctUntilChanged()

    /**
     * Appended to a running job, so files a scan queues while it runs are
     * picked up. Reading is CPU work, so it waits while the battery is low.
     */
    override fun indexNow() {
        workManager.enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request())
    }

    override fun readNow() {
        workManager.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request())
    }

    override fun readScansWhenCharging() {
        val request = OneTimeWorkRequestBuilder<OcrWorker>()
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_DELAY)
            .build()
        workManager.enqueueUniqueWork(OCR_WORK, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Android stops long jobs when the phone runs hot or the app's background
     * time runs out. The default backoff doubles the wait after every stop,
     * up to hours; a flat minute lets reading resume as soon as Android allows.
     */
    private fun request() = OneTimeWorkRequestBuilder<IndexWorker>()
        .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
        .setBackoffCriteria(BackoffPolicy.LINEAR, RETRY_DELAY)
        .build()

    private companion object {
        const val WORK = "text-index"
        const val OCR_WORK = "ocr"
        val RETRY_DELAY: Duration = Duration.ofMinutes(1)
    }
}
