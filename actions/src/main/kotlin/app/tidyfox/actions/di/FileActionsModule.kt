package app.tidyfox.actions.di

import android.content.Context
import app.tidyfox.actions.AndroidMediaScanNotifier
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.JournaledFileActionExecutor
import app.tidyfox.actions.TrashPurger
import app.tidyfox.actions.ZipArchiver
import app.tidyfox.actions.work.TrashPurgeScheduler
import app.tidyfox.actions.work.WorkManagerTrashPurgeScheduler
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.FileIndex
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object FileActionsModule {

    /** One executor for the whole app, so its lock really serializes every change. */
    @Provides
    @Singleton
    fun provideFileActionExecutor(
        @ApplicationContext context: Context,
        journal: ActionJournal,
        index: FileIndex,
        roots: StorageRoots,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): FileActionExecutor = JournaledFileActionExecutor(
        journal = journal,
        index = index,
        roots = roots,
        archiver = ZipArchiver(),
        notifier = AndroidMediaScanNotifier(context),
        purger = TrashPurger(journal, roots, clock),
        clock = clock,
        ioDispatcher = ioDispatcher,
    )

    @Provides
    fun provideTrashPurgeScheduler(@ApplicationContext context: Context): TrashPurgeScheduler =
        WorkManagerTrashPurgeScheduler(context)
}
