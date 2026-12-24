package app.tidyfox

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.work.TrashPurgeScheduler
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.extract.DocumentThumbnails
import app.tidyfox.extract.work.IndexScheduler
import app.tidyfox.notify.DueReminderWorker
import app.tidyfox.scanner.work.FileScanScheduler
import app.tidyfox.scanner.work.NewFileWatch
import app.tidyfox.ui.photos.common.MediaThumbnailFetcher
import app.tidyfox.ui.preview.DocThumbnailFetcher
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

@HiltAndroidApp
class TidyfoxApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var fileActions: FileActionExecutor

    @Inject
    lateinit var trashPurge: TrashPurgeScheduler

    @Inject
    lateinit var scanScheduler: FileScanScheduler

    @Inject
    lateinit var indexScheduler: IndexScheduler

    @Inject
    lateinit var newFileWatch: NewFileWatch

    @Inject
    lateinit var thumbnails: DocumentThumbnails

    @Inject
    @ApplicationScope
    lateinit var appScope: CoroutineScope

    override fun onCreate() {
        super.onCreate()
        trashPurge.scheduleDaily()
        DueReminderWorker.scheduleDaily(this)
        settleUnfinishedActions()
        readTextAfterEachScan()
    }

    /**
     * Every finished scan may have queued new or changed files, so the
     * indexing job follows it. The last scan is also reported once at start,
     * which resumes indexing left unfinished last time.
     */
    private fun readTextAfterEachScan() {
        appScope.launch {
            scanScheduler.lastScan
                .filterNotNull()
                .distinctUntilChangedBy { it.finishedAt }
                .collect {
                    indexScheduler.indexNow()
                    // Here, not at start: it needs the access that made the scan possible.
                    newFileWatch.start()
                }
        }
    }

    /**
     * A new process is never in the middle of a batch, so any journal row
     * still pending was cut off by a crash or by Android ending the app.
     * Settle it from what is on disk now.
     */
    private fun settleUnfinishedActions() {
        appScope.launch {
            try {
                fileActions.reconcile()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Rows stay as they are and are settled on the next start. Never log file names.
                Log.w(TAG, "Could not settle unfinished actions: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Lets WorkManager create workers through Hilt, so they get their dependencies injected. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    /**
     * Document first pages, drawn by Tidyfox itself; photo thumbnails (v1.1)
     * from Android's thumbnail cache. Coil has no network module at all.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(DocThumbnailFetcher.Factory(thumbnails))
                add(DocThumbnailFetcher.Key())
                add(MediaThumbnailFetcher.Factory())
            }
            .build()

    private companion object {
        const val TAG = "Tidyfox"
    }
}
