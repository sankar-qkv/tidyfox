package app.tidyfox.extract.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Starts the indexing job; call it after every scan that may have queued files. */
interface IndexScheduler {
    val isIndexing: Flow<Boolean>

    fun indexNow()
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
        val request = OneTimeWorkRequestBuilder<IndexWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private companion object {
        const val WORK = "text-index"
    }
}
