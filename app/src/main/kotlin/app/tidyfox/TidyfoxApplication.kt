package app.tidyfox

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.tidyfox.actions.ActionExecutor
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.scanner.access.MediaAccess
import app.tidyfox.scanner.access.MediaAccessChecker
import app.tidyfox.ui.common.MediaThumbnailFetcher
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class TidyfoxApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var actionExecutor: ActionExecutor

    @Inject
    lateinit var accessChecker: MediaAccessChecker

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        settleUnfinishedActions()
    }

    /**
     * A new process has no Android dialog open, so any journal row still
     * pending was cut off by a crash or by Android ending the app. Settle it
     * from what MediaStore says now.
     */
    private fun settleUnfinishedActions() {
        val access = accessChecker.currentAccess()
        if (access == MediaAccess.DENIED) return
        appScope.launch {
            try {
                actionExecutor.reconcile(canSeeAllMedia = access == MediaAccess.FULL)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Rows stay as they are and are settled on the next start.
                Log.w(TAG, "Could not settle unfinished actions", e)
            }
        }
    }

    /** Lets WorkManager create workers through Hilt, so they get their dependencies injected. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    /** Thumbnails come from Android's thumbnail cache; Coil has no network module at all. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(MediaThumbnailFetcher.Factory()) }
            .build()

    private companion object {
        const val TAG = "Tidyfox"
    }
}
