package app.tidyfox.extract.di

import android.content.Context
import android.net.Uri
import app.tidyfox.core.common.IoDispatcher
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.extract.ContentHasher
import app.tidyfox.extract.DocumentIndexer
import app.tidyfox.extract.DocumentLabeler
import app.tidyfox.extract.DocumentSource
import app.tidyfox.extract.DocumentThumbnails
import app.tidyfox.extract.OfficeXmlExtractor
import app.tidyfox.extract.PdfTextExtractor
import app.tidyfox.extract.PlainTextExtractor
import app.tidyfox.extract.downloads.NewDownloads
import app.tidyfox.extract.downloads.NewDownloadsListener
import app.tidyfox.extract.ocr.MlKitScanReader
import app.tidyfox.extract.ocr.OcrIndexer
import app.tidyfox.extract.work.IndexScheduler
import app.tidyfox.extract.work.WorkManagerIndexScheduler
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileNotFoundException
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher

@Module
@InstallIn(SingletonComponent::class)
object ExtractModule {

    @Provides
    @Singleton
    fun provideDocumentIndexer(
        @ApplicationContext context: Context,
        textIndex: TextIndex,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DocumentIndexer = DocumentIndexer(
        textIndex = textIndex,
        extractors = listOf(
            PdfTextExtractor(initialize = { PDFBoxResourceLoader.init(context) }),
            OfficeXmlExtractor(),
            PlainTextExtractor(),
        ),
        sourceOf = { file -> sourceOf(context, file) },
        clock = clock,
        ioDispatcher = ioDispatcher,
    )

    @Provides
    fun provideDocumentLabeler(
        @ApplicationContext context: Context,
        textIndex: TextIndex,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DocumentLabeler {
        val prefs = context.getSharedPreferences("text_index", Context.MODE_PRIVATE)
        val version = object : DocumentLabeler.RulesVersion {
            override fun get() = prefs.getInt(KEY_LABEL_RULES, 0)

            override fun set(version: Int) {
                prefs.edit().putInt(KEY_LABEL_RULES, version).apply()
            }
        }
        return DocumentLabeler(textIndex, ioDispatcher, version)
    }

    private const val KEY_LABEL_RULES = "label_rules_version"

    @Provides
    fun provideNewDownloads(
        @ApplicationContext context: Context,
        notes: FileNotes,
        listener: NewDownloadsListener,
        clock: Clock,
    ): NewDownloads {
        val prefs = context.getSharedPreferences("new_downloads", Context.MODE_PRIVATE)
        val lastSeen = object : NewDownloads.LastSeen {
            override fun get() = prefs.getLong(KEY_LAST_SEEN, -1).takeIf { it >= 0 }

            override fun set(id: Long) = prefs.edit().putLong(KEY_LAST_SEEN, id).apply()
        }
        return NewDownloads(notes, lastSeen, listener, clock)
    }

    private const val KEY_LAST_SEEN = "last_seen_file_id"

    @Provides
    @Singleton
    fun provideOcrIndexer(
        @ApplicationContext context: Context,
        textIndex: TextIndex,
        clock: Clock,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): OcrIndexer = OcrIndexer(textIndex, MlKitScanReader(context) { file -> sourceOf(context, file) }, clock, ioDispatcher)

    @Provides
    fun provideContentHasher(
        @ApplicationContext context: Context,
        groups: GroupIndex,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): ContentHasher = ContentHasher(groups, { file -> sourceOf(context, file) }, ioDispatcher)

    @Provides
    @Singleton
    fun provideDocumentThumbnails(@ApplicationContext context: Context): DocumentThumbnails = DocumentThumbnails(context)

    @Provides
    fun provideIndexScheduler(@ApplicationContext context: Context): IndexScheduler = WorkManagerIndexScheduler(context)

    /** A real path is read as a file; a picked-folder document through the resolver, read-only. */
    private fun sourceOf(context: Context, file: FileItem): DocumentSource =
        if (file.isPickedFolderFile) {
            val uri = Uri.parse(file.path)
            DocumentSource(file = null) {
                context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(file.path)
            }
        } else {
            DocumentSource.of(File(file.path))
        }
}
