package app.tidyfox.actions.di

import android.content.Context
import app.tidyfox.actions.ActionExecutor
import app.tidyfox.actions.JournaledActionExecutor
import app.tidyfox.actions.mediastore.AndroidMediaStoreGateway
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.MediaIndex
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
object ActionsModule {

    /** A singleton: it tracks which batches have Android's dialog open. */
    @Provides
    @Singleton
    fun provideActionExecutor(
        @ApplicationContext context: Context,
        journal: ActionJournal,
        index: MediaIndex,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): ActionExecutor = JournaledActionExecutor(
        gateway = AndroidMediaStoreGateway(context, ioDispatcher),
        journal = journal,
        index = index,
        clock = clock,
        ioDispatcher = ioDispatcher,
    )
}
