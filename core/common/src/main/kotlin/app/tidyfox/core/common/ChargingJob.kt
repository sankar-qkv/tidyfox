package app.tidyfox.core.common

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Heavy work that runs only while the phone charges, for as long as Android
 * allows, and carries on at the next chance.
 *
 * It uses JobScheduler directly. WorkManager can go on running a worker whose
 * system job is gone (after the app was swiped away, say); Android then sees
 * an idle app and freezes it, and the work hangs until the app is opened.
 */
abstract class ChargingJobService : JobService() {

    protected open val dispatcher: CoroutineDispatcher = Dispatchers.Default

    private val scope by lazy { CoroutineScope(SupervisorJob() + dispatcher) }
    private var running: Job? = null

    /** Does what is left to do, saving as it goes, and returns soon after [shouldStop] turns true. */
    protected abstract suspend fun work(shouldStop: () -> Boolean)

    final override fun onStartJob(params: JobParameters): Boolean {
        val turnEnds = SystemClock.elapsedRealtime() + TURN_MS
        fun turnIsOver() = SystemClock.elapsedRealtime() >= turnEnds
        running = scope.launch {
            var failed = false
            try {
                work(shouldStop = { !isActive || !isPluggedIn() || turnIsOver() })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Queued again the next time the app opens.
                failed = true
            }
            ensureActive()
            jobFinished(params, false)
            // Unplugged or out of time: a new job does the rest, without the
            // waiting time Android adds to a job it had to stop.
            if (!failed && (turnIsOver() || !isPluggedIn())) queueWhenCharging(params.jobId, this@ChargingJobService.javaClass)
        }
        return true
    }

    /** Android needs the phone back (heat, a time limit, no charger): run again later. */
    final override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }
}

/** Queues [service] for the next charge; nothing happens if it is already queued or running. */
fun Context.runWhenCharging(jobId: Int, service: Class<out ChargingJobService>) {
    val scheduler = getSystemService(JobScheduler::class.java)
    if (scheduler.getPendingJob(jobId) == null) queueWhenCharging(jobId, service)
}

private fun Context.queueWhenCharging(jobId: Int, service: Class<out ChargingJobService>) {
    getSystemService(JobScheduler::class.java).schedule(
        JobInfo.Builder(jobId, ComponentName(this, service))
            .setRequiresCharging(true)
            .setRequiresBatteryNotLow(true)
            .setBackoffCriteria(RETRY_DELAY_MS, JobInfo.BACKOFF_POLICY_LINEAR)
            .setPersisted(true)
            .build(),
    )
}

/** WorkManager numbers its own jobs from 0 up, so ours sit far above. */
object ChargingJobIds {
    const val READ_SCANS = 1_000_000_001
    const val PREPARE_VECTORS = 1_000_000_002
}

private const val RETRY_DELAY_MS = 60_000L

/**
 * Android stops a job after ten minutes and counts that as a failure: each
 * one makes the next wait longer and lowers its priority. So jobs end first.
 */
private const val TURN_MS = 9 * 60_000L
