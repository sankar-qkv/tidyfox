package app.tidyfox.photos.scan.di

import android.content.Context
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.photos.scan.MediaScanner
import app.tidyfox.photos.scan.MediaStoreSource
import app.tidyfox.photos.scan.access.AndroidMediaAccessChecker
import app.tidyfox.photos.scan.access.MediaAccessChecker
import app.tidyfox.photos.scan.work.PhotoScanScheduler
import app.tidyfox.photos.scan.work.WorkManagerPhotoScanScheduler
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
object PhotoScannerModule {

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
    fun provideScanScheduler(@ApplicationContext context: Context): PhotoScanScheduler =
        WorkManagerPhotoScanScheduler(context)
}
