package app.tidyfox.core.common.di

import android.content.Context
import app.tidyfox.core.common.AndroidStorageRoots
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.common.StorageRoots
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CommonModule {

    /** Wall clock in UTC. Code asks for a Clock instead of calling Instant.now(), so tests control time. */
    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemUTC()

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    /** One failing job never cancels the others. */
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    fun provideStorageRoots(@ApplicationContext context: Context): StorageRoots = AndroidStorageRoots(context)
}
