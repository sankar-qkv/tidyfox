package app.tidyfox.scanner.di

import android.content.Context
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.FileIndex
import app.tidyfox.scanner.FileScanner
import app.tidyfox.scanner.FileWalker
import app.tidyfox.scanner.PickedFolderWalker
import app.tidyfox.scanner.access.AndroidFileAccessChecker
import app.tidyfox.scanner.access.FileAccessChecker
import app.tidyfox.scanner.access.ProviderDocumentTree
import app.tidyfox.scanner.work.FileScanScheduler
import app.tidyfox.scanner.work.JobNewFileWatch
import app.tidyfox.scanner.work.NewFileWatch
import app.tidyfox.scanner.work.WorkManagerFileScanScheduler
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
object ScannerModule {

    /** One scanner for the whole app, so its lock really prevents overlapping scans. */
    @Provides
    @Singleton
    fun provideFileScanner(
        @ApplicationContext context: Context,
        index: FileIndex,
        roots: StorageRoots,
        accessChecker: FileAccessChecker,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): FileScanner = FileScanner(
        index = index,
        roots = roots,
        accessChecker = accessChecker,
        walker = FileWalker(),
        pickedWalker = PickedFolderWalker(ProviderDocumentTree(context)),
        clock = clock,
        ioDispatcher = ioDispatcher,
    )

    @Provides
    fun provideFileAccessChecker(@ApplicationContext context: Context): FileAccessChecker =
        AndroidFileAccessChecker(context)

    @Provides
    fun provideFileScanScheduler(@ApplicationContext context: Context): FileScanScheduler =
        WorkManagerFileScanScheduler(context)

    @Provides
    fun provideNewFileWatch(@ApplicationContext context: Context, access: FileAccessChecker): NewFileWatch =
        JobNewFileWatch(context, access)
}
