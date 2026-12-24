package app.tidyfox.core.db.di

import android.content.Context
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.RoomFileIndex
import app.tidyfox.core.db.RoomFileNotes
import app.tidyfox.core.db.RoomGroupIndex
import app.tidyfox.core.db.RoomSearchIndex
import app.tidyfox.core.db.RoomTextIndex
import app.tidyfox.core.db.SearchIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.db.photo.MediaIndex
import app.tidyfox.core.db.RoomActionJournal
import app.tidyfox.core.db.photo.RoomMediaIndex
import app.tidyfox.core.db.TidyfoxDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * An opaque handle to the one open database, so every store shares it. Its
 * contents stay internal to :core:db.
 */
class DatabaseHandle internal constructor(internal val database: TidyfoxDatabase)

/** Exposes only public interfaces; the Room classes behind them stay internal. */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabaseHandle(@ApplicationContext context: Context): DatabaseHandle =
        DatabaseHandle(TidyfoxDatabase.create(context))

    @Provides
    @Singleton
    fun provideMediaIndex(handle: DatabaseHandle): MediaIndex = RoomMediaIndex(handle.database)

    @Provides
    @Singleton
    fun provideActionJournal(handle: DatabaseHandle): ActionJournal = RoomActionJournal(handle.database)

    @Provides
    @Singleton
    fun provideFileIndex(handle: DatabaseHandle): FileIndex = RoomFileIndex(handle.database)

    @Provides
    @Singleton
    fun provideTextIndex(handle: DatabaseHandle): TextIndex = RoomTextIndex(handle.database)

    @Provides
    @Singleton
    fun provideSearchIndex(handle: DatabaseHandle): SearchIndex = RoomSearchIndex(handle.database)

    @Provides
    @Singleton
    fun provideGroupIndex(handle: DatabaseHandle): GroupIndex = RoomGroupIndex(handle.database)

    @Provides
    @Singleton
    fun provideFileNotes(handle: DatabaseHandle): FileNotes = RoomFileNotes(handle.database)
}
