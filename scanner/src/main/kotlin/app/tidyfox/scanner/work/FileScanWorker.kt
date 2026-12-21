package app.tidyfox.scanner.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.scanner.FileScanner
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * Runs one [FileScanner] scan in the background and records how it went.
 * If the app is closed mid-scan, WorkManager reruns it; a scan writes nothing
 * for a volume until that volume's walk has finished.
 */
@HiltWorker
internal class FileScanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanner: FileScanner,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        ScanHistory(applicationContext).save(scanner.scan())
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Typically access revoked mid-scan. Retry a few times with backoff.
        if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
