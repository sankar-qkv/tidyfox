package app.tidyfox.scanner.di

import android.content.Context
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.db.MediaIndex
import app.tidyfox.scanner.MediaScanner
import app.tidyfox.scanner.MediaStoreSource
import app.tidyfox.scanner.access.AndroidMediaAccessChecker
import app.tidyfox.scanner.access.MediaAccessChecker
import app.tidyfox.scanner.work.ScanScheduler
import app.tidyfox.scanner.work.WorkManagerScanScheduler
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
    fun provideMediaScanner(
        @ApplicationContext context: Context,
        index: MediaIndex,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): MediaScanner = MediaScanner(MediaStoreSource(context), index, clock, ioDispatcher)

    @Provides
    fun provideMediaAccessChecker(@ApplicationContext context: Context): MediaAccessChecker =
        AndroidMediaAccessChecker(context)

    @Provides
    fun provideScanScheduler(@ApplicationContext context: Context): ScanScheduler =
        WorkManagerScanScheduler(context)
}
