package app.tidyfox.photos.scan.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Starts background scans and reports whether one is under way. UI code never runs a scan itself. */
interface PhotoScanScheduler {

    /** True while a scan is queued or running. */
    val isScanning: Flow<Boolean>

    fun scanNow(forceFull: Boolean)
}

/**
 * Queues scans as unique work. A request made while a scan runs is appended
 * and runs after it, so a widened permission granted mid-scan is never lost.
 */
internal class WorkManagerPhotoScanScheduler(private val context: Context) : PhotoScanScheduler {

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override val isScanning: Flow<Boolean>
        get() = workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)
            .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } }
            .distinctUntilChanged()

    override fun scanNow(forceFull: Boolean) {
        val request = OneTimeWorkRequestBuilder<PhotoScanWorker>()
            .setInputData(workDataOf(PhotoScanWorker.KEY_FORCE_FULL to forceFull))
            .build()
        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private companion object {
        const val UNIQUE_WORK_NAME = "media-scan"
    }
}
