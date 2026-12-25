package app.tidyfox.notify

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tidyfox.core.db.FileNotes
import app.tidyfox.extract.downloads.NewDownloadsListener
import app.tidyfox.settings.AppSettings
import app.tidyfox.ui.downloads.today
import dagger.Module
import dagger.Provides
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Tells the user once when files reach the day they set. It only tells:
 * the files stay where they are until the user reviews them.
 */
class DueReminder @Inject constructor(private val notes: FileNotes, private val notifier: Notifier, private val clock: Clock) {
    suspend fun remind() {
        val due = notes.observe().first().filter { it.isDue(clock.today()) }
        val untold = due.filter { !it.isReminded }
        if (untold.isNotEmpty() && notifier.remindDue(due.size)) notes.markReminded(untold.map { it.item.file.id })
    }
}

@HiltWorker
internal class DueReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val reminder: DueReminder,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        reminder.remind()
        return Result.success()
    }

    companion object {
        fun scheduleDaily(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "keep-until-reminder",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DueReminderWorker>(1, TimeUnit.DAYS).build(),
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object NotifyModule {

    @Provides
    fun provideNotifier(@ApplicationContext context: Context, settings: AppSettings): Notifier = AndroidNotifier(context, settings)

    @Provides
    fun provideNewDownloadsListener(notes: FileNotes, notifier: Notifier): NewDownloadsListener =
        NewDownloadsListener { notifier.askAboutNew(notes.observe().first().filter { it.noticedAt != null }) }
}
