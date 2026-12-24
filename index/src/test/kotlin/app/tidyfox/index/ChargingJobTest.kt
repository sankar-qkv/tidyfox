package app.tidyfox.index

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import app.tidyfox.core.common.ChargingJobService
import app.tidyfox.core.common.runWhenCharging
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowJobService
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class ChargingJobTest {

    class TestJob : ChargingJobService() {
        override val dispatcher = Dispatchers.Unconfined
        val gate = CompletableDeferred<Unit>()
        var shouldStop: () -> Boolean = { false }
        var completed = false

        override suspend fun work(shouldStop: () -> Boolean) {
            this.shouldStop = shouldStop
            gate.await()
            completed = true
        }
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val job = Robolectric.setupService(TestJob::class.java)
    private val shadow = shadowOf(job) as ShadowJobService

    @Suppress("DEPRECATION") // The only way to set the battery state a test sees.
    private fun plug(type: Int) = context.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, type))

    /** The test's job parameters carry job number 0. */
    private fun queued() = context.getSystemService(JobScheduler::class.java).getPendingJob(0) != null

    @Before
    fun plugIn() = plug(BatteryManager.BATTERY_PLUGGED_AC)

    @Test
    fun theSystemJobLastsExactlyAsLongAsTheWork() {
        job.startForTest()
        assertThat(shadow.isJobFinished).isFalse()

        job.gate.complete(Unit)
        assertThat(shadow.isJobFinished).isTrue()
        assertThat(queued()).isFalse()
    }

    @Test
    fun workEndsBeforeAndroidsTimeLimitAndANewJobDoesTheRest() {
        job.startForTest()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(8))
        assertThat(job.shouldStop()).isFalse()

        ShadowSystemClock.advanceBy(Duration.ofMinutes(1))
        assertThat(job.shouldStop()).isTrue()
        job.gate.complete(Unit)
        assertThat(shadow.isJobFinished).isTrue()
        assertThat(shadow.isRescheduleNeeded).isFalse()
        assertThat(queued()).isTrue()
    }

    @Test
    fun unpluggedWorkStopsAndIsQueuedAgain() {
        job.startForTest()
        assertThat(job.shouldStop()).isFalse()

        plug(0)
        assertThat(job.shouldStop()).isTrue()
        job.gate.complete(Unit)
        assertThat(queued()).isTrue()
    }

    @Test
    fun aJobAndroidStopsIsQueuedAgainAndEndsItsWork() {
        job.startForTest()

        assertThat(job.stopForTest()).isTrue()
        assertThat(job.shouldStop()).isTrue()
        assertThat(job.completed).isFalse()
        assertThat(shadow.isJobFinished).isFalse()
    }

    @Test
    fun queueingTwiceKeepsTheFirstJob() {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        context.runWhenCharging(7, TestJob::class.java)
        val first = scheduler.getPendingJob(7)
        context.runWhenCharging(7, TestJob::class.java)

        assertThat(scheduler.getPendingJob(7)).isSameInstanceAs(first)
        assertThat(first!!.isRequireCharging).isTrue()
        assertThat(first.isPersisted).isTrue()
    }
}

// JobParameters has no public constructor; the service only hands it back.
private val jobParameters = ReflectionHelpers.newInstance(JobParameters::class.java)
private fun ChargingJobService.startForTest() = onStartJob(jobParameters)
private fun ChargingJobService.stopForTest() = onStopJob(jobParameters)
