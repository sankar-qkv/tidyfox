package app.tidyfox.index.di

import android.content.Context
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.SearchIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.index.CommandFinder
import app.tidyfox.index.DocumentSearch
import app.tidyfox.index.E5Embedder
import app.tidyfox.index.LibraryCommandFinder
import app.tidyfox.index.LibraryGrouper
import app.tidyfox.index.SimilarFiles
import app.tidyfox.index.VectorBuilder
import app.tidyfox.index.work.VectorScheduler
import app.tidyfox.index.work.JobVectorScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object IndexModule {

    /** Search and the background job each load the model themselves, so closing one never stops the other. */
    @Provides
    @Singleton
    fun provideDocumentSearch(
        @ApplicationContext context: Context,
        searchIndex: SearchIndex,
        textIndex: TextIndex,
        @IoDispatcher dispatcher: CoroutineDispatcher,
    ): DocumentSearch = DocumentSearch(searchIndex, textIndex.observeDocuments(MAX_FILES), E5Embedder(context, E5Embedder.FOREGROUND_THREADS), dispatcher)

    @Provides
    fun provideVectorBuilder(
        @ApplicationContext context: Context,
        searchIndex: SearchIndex,
        @IoDispatcher dispatcher: CoroutineDispatcher,
    ): VectorBuilder = VectorBuilder(searchIndex, E5Embedder(context, E5Embedder.BACKGROUND_THREADS), dispatcher)

    /** One instance, so two background jobs never group at the same time. */
    @Provides
    @Singleton
    fun provideLibraryGrouper(
        @ApplicationContext context: Context,
        groups: GroupIndex,
        textIndex: TextIndex,
        searchIndex: SearchIndex,
        @IoDispatcher dispatcher: CoroutineDispatcher,
    ): LibraryGrouper {
        val prefs = context.getSharedPreferences("groups", Context.MODE_PRIVATE)
        val lastStamp = object : LibraryGrouper.LastStamp {
            override fun get(): String? = prefs.getString(KEY_STAMP, null)

            override fun set(stamp: String) = prefs.edit().putString(KEY_STAMP, stamp).apply()
        }
        return LibraryGrouper(groups, { id -> textIndex.chunks(id).map { it.text } }, searchIndex, lastStamp, dispatcher)
    }

    @Provides
    fun provideCommandFinder(files: FileIndex, textIndex: TextIndex, groups: GroupIndex, search: DocumentSearch): CommandFinder =
        LibraryCommandFinder(files, textIndex.observeDocuments(MAX_FILES), groups, search)

    @Provides
    fun provideSimilarFiles(groups: GroupIndex, @IoDispatcher dispatcher: CoroutineDispatcher): SimilarFiles = SimilarFiles(groups, dispatcher)

    @Provides
    fun provideVectorScheduler(@ApplicationContext context: Context): VectorScheduler = JobVectorScheduler(context)

    private const val KEY_STAMP = "library_stamp"
    private const val MAX_FILES = 20_000
}
