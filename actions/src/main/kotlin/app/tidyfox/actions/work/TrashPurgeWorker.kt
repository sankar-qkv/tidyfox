package app.tidyfox.actions.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tidyfox.actions.FileActionExecutor
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Once a day, removes trash older than 30 days. */
@HiltWorker
internal class TrashPurgeWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val executor: FileActionExecutor,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        executor.purgeExpired()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}

/** Keeps the daily purge scheduled. */
fun interface TrashPurgeScheduler {
    fun scheduleDaily()
}

internal class WorkManagerTrashPurgeScheduler(private val context: Context) : TrashPurgeScheduler {
    override fun scheduleDaily() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "trash-purge",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TrashPurgeWorker>(1, TimeUnit.DAYS).build(),
        )
    }
}
