package app.tidyfox.scanner.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.tidyfox.scanner.FileScanResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.concurrent.TimeUnit

/** Starts background scans and reports on them. UI code never runs a scan itself. */
interface FileScanScheduler {

    /** True while a scan is queued or running. */
    val isScanning: Flow<Boolean>

    /** The last finished scan, or null before the first one. */
    val lastScan: Flow<FileScanResult?>

    fun scanNow()

    /** A daily scan while the battery is not low, so the index stays current without the app open. */
    fun scheduleDaily()
}

internal class WorkManagerFileScanScheduler(private val context: Context) : FileScanScheduler {

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    override val isScanning: Flow<Boolean>
        get() = combine(
            workManager.getWorkInfosForUniqueWorkFlow(NOW_WORK),
            workManager.getWorkInfosForUniqueWorkFlow(DAILY_WORK),
        ) { now, daily ->
            now.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } ||
                daily.any { it.state == WorkInfo.State.RUNNING }
        }.distinctUntilChanged()

    override val lastScan: Flow<FileScanResult?> get() = ScanHistory(context).observe()

    /** A request made while a scan runs is appended, so a widened access granted mid-scan is never lost. */
    override fun scanNow() {
        workManager.enqueueUniqueWork(
            NOW_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<FileScanWorker>().build(),
        )
    }

    override fun scheduleDaily() {
        val request = PeriodicWorkRequestBuilder<FileScanWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        workManager.enqueueUniquePeriodicWork(DAILY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val NOW_WORK = "file-scan"
        const val DAILY_WORK = "file-scan-daily"
    }
}
