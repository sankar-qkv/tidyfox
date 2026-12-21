package app.tidyfox.photos.scan.work

import android.content.Context
import androidx.core.content.edit
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.core.model.photo.BucketClassifier
import app.tidyfox.photos.scan.MediaScanner
import app.tidyfox.photos.scan.access.MediaAccess
import app.tidyfox.photos.scan.access.MediaAccessChecker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/**
 * Runs one [MediaScanner] scan in the background. Survives the app being
 * closed mid-scan: WorkManager reruns it, and the scanner's progress is only
 * saved once a scan finishes.
 */
@HiltWorker
internal class PhotoScanWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val scanner: MediaScanner,
    private val accessChecker: MediaAccessChecker,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val access = accessChecker.currentAccess()
        if (!PhotoScanPolicy.shouldScan(access)) return Result.success()

        val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastScanAccess = prefs.getString(KEY_LAST_SCAN_ACCESS, null)
            ?.let { saved -> MediaAccess.entries.firstOrNull { it.name == saved } }
        val lastScanRules = prefs.getInt(KEY_LAST_SCAN_RULES, NO_RULES).takeIf { it != NO_RULES }
        val forceFull = PhotoScanPolicy.mustBeFull(
            requested = inputData.getBoolean(KEY_FORCE_FULL, false),
            access = access,
            lastScanAccess = lastScanAccess,
            rulesVersion = BucketClassifier.RULES_VERSION,
            lastScanRulesVersion = lastScanRules,
        )

        return try {
            scanner.scan(forceFull)
            prefs.edit {
                putString(KEY_LAST_SCAN_ACCESS, access.name)
                putInt(KEY_LAST_SCAN_RULES, BucketClassifier.RULES_VERSION)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Typically a SecurityException after access was revoked mid-scan,
            // or a MediaStore hiccup. Retry a few times with backoff.
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    internal companion object {
        const val KEY_FORCE_FULL = "force_full"
        private const val PREFS_NAME = "scanner"
        private const val KEY_LAST_SCAN_ACCESS = "last_scan_access"
        private const val KEY_LAST_SCAN_RULES = "last_scan_rules"
        private const val NO_RULES = -1
        private const val MAX_ATTEMPTS = 3
    }
}
