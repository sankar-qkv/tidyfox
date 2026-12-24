package app.tidyfox.scanner.work

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.edit
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.scanner.access.FileAccessChecker
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Has Android wake Tidyfox when files change, so a new download is noticed with the app closed. */
fun interface NewFileWatch {
    /** Call at every app start: Android forgets the watch when the phone restarts. */
    fun start()
}

internal class JobNewFileWatch(private val context: Context, private val access: FileAccessChecker) : NewFileWatch {
    override fun start() {
        if (access.current() != FileAccess.ALL_FILES) return
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(NewFileJobService.JOB_ID) == null) NewFileJobService.schedule(context)
    }
}

/**
 * Runs shortly after something changes in Android's own file index, and
 * starts a scan if a file other than a photo, video or song was added or
 * changed. Taking photos all day therefore costs a small query, not a scan.
 */
@AndroidEntryPoint
internal class NewFileJobService : JobService() {

    @Inject lateinit var scanScheduler: FileScanScheduler

    @Inject @ApplicationScope
    lateinit var appScope: CoroutineScope

    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = appScope.launch(Dispatchers.IO) {
            try {
                if (hasNewFiles()) scanScheduler.scanNow()
            } catch (_: RuntimeException) {
                // Access taken away or Android's index not ready: the daily scan still finds the file.
            }
            // A watch fires once. Setting it again under the same id also ends this run.
            schedule(this@NewFileJobService)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }

    /** Android numbers every change to its file index; anything above the last number seen is new. */
    private fun hasNewFiles(): Boolean {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = MediaStore.getGeneration(this, MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val last = prefs.getLong(KEY_GENERATION, -1)
        prefs.edit { putLong(KEY_GENERATION, now) }
        // First run, or Android rebuilt its index and counts from zero again.
        if (last !in 0..now) return true
        val mediaType = MediaStore.Files.FileColumns.MEDIA_TYPE
        val query = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.MediaColumns.GENERATION_MODIFIED} > ? AND $mediaType NOT IN (?, ?, ?)",
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    last.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO.toString(),
                ),
            )
            // A file an app wrote by its path can stay "pending" long after it is complete.
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return contentResolver.query(files, arrayOf(MediaStore.Files.FileColumns._ID), query, null)?.use { it.count > 0 } ?: false
    }

    companion object {
        /** WorkManager numbers its own jobs from 0 up, so ours sit far above. */
        const val JOB_ID = 1_000_000_003
        private const val PREFS = "new_file_watch"
        private const val KEY_GENERATION = "generation"

        /** Wait for a download to settle, but not for a busy phone to go quiet. */
        private const val SETTLE_MS = 5_000L
        private const val LONGEST_WAIT_MS = 60_000L

        fun schedule(context: Context) {
            val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, NewFileJobService::class.java))
                    .addTriggerContentUri(JobInfo.TriggerContentUri(files, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(SETTLE_MS)
                    .setTriggerContentMaxDelay(LONGEST_WAIT_MS)
                    .build(),
            )
        }
    }
}
