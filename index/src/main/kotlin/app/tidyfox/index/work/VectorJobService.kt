package app.tidyfox.index.work

import android.content.Context
import android.os.PowerManager
import app.tidyfox.core.common.ChargingJobIds
import app.tidyfox.core.common.ChargingJobService
import app.tidyfox.core.common.runWhenCharging
import app.tidyfox.index.LibraryGrouper
import app.tidyfox.index.VectorBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** Queues the job that prepares search by meaning. */
interface VectorScheduler {
    /** Runs the next time the phone charges; nothing happens if a run is already queued. */
    fun prepareWhenCharging()
}

internal class JobVectorScheduler(private val context: Context) : VectorScheduler {
    override fun prepareWhenCharging() = context.runWhenCharging(ChargingJobIds.PREPARE_VECTORS, VectorJobService::class.java)
}

/**
 * Prepares search by meaning while the phone charges. Search by word works
 * without it. A run Android stops carries on where it left off.
 */
@AndroidEntryPoint
internal class VectorJobService : ChargingJobService() {

    @Inject lateinit var builder: VectorBuilder
    @Inject lateinit var grouper: LibraryGrouper

    override suspend fun work(shouldStop: () -> Boolean) {
        val power = getSystemService(PowerManager::class.java)
        builder.build(
            shouldStop = shouldStop,
            rest = { if (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_LIGHT) delay(REST_WHEN_WARM) },
        )
        if (!shouldStop()) grouper.groupIfNeeded(shouldStop)
    }

    private companion object {
        /**
         * One level warmer and Android stops every background job until the phone
         * has cooled down well, so a warm phone gets a break after every batch.
         */
        val REST_WHEN_WARM = 4.seconds
    }
}
