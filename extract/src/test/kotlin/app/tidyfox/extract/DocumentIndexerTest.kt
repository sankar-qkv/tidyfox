package app.tidyfox.extract

import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
@RunWith(RobolectricTestRunner::class)
class DocumentIndexerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val index = InMemoryTextIndex()
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)

    private val extractors = listOf(
        PdfTextExtractor(initialize = { PDFBoxResourceLoader.init(RuntimeEnvironment.getApplication()) }),
        OfficeXmlExtractor(),
        PlainTextExtractor(),
    )

    private fun indexer(extractors: List<Extractor> = this.extractors) = DocumentIndexer(
        textIndex = index,
        extractors = extractors,
        sourceOf = { DocumentSource.of(File(it.path)) },
        clock = clock,
        ioDispatcher = UnconfinedTestDispatcher(),
    )

    private var nextId = 1L

    private fun pending(fixture: String? = null, name: String = fixture!!, modified: Long = 1_700_000_000, bytes: ByteArray? = null): FileItem {
        val file = File(temp.root, name)
        file.writeBytes(bytes ?: Fixtures.file(fixture!!).readBytes())
        return FileItem(
            id = nextId++, path = file.path, name = name, ext = extensionOf(name), folder = "",
            sizeBytes = file.length(), dateModified = Instant.ofEpochSecond(modified), indexStatus = IndexStatus.PENDING,
        ).also { index.files[it.id] = it }
    }

    @Test
    fun readsEveryKindAndStoresCleanChunksPageByPage() = runTest {
        val pdf = pending("text.pdf")
        val pptx = pending("slides.pptx")
        val docx = pending("lab.docx")
        val md = pending("notes.md")

        val result = indexer().indexPending()

        assertThat(result).isEqualTo(IndexRunResult(read = 4, needOcr = 0, failed = 0, changedMeanwhile = 0))
        listOf(pdf, pptx, docx, md).forEach { assertThat(index.status(it)).isEqualTo(IndexStatus.TEXT) }
        val pdfChunks = index.chunks.getValue(pdf.id)
        assertThat(pdfChunks.map { it.page }).containsExactly(1, 2, 3).inOrder()
        // The college name and "Page n of 3" were on every page: cleaned away. The hyphenated word is whole.
        assertThat(pdfChunks.joinToString("\n") { it.text }).doesNotContain("Tidyfox Institute")
        assertThat(pdfChunks.joinToString("\n") { it.text }).doesNotContain("Page 1 of 3")
        assertThat(pdfChunks[0].text).contains("Functional dependencies describe how attributes")
        with(index.docs.getValue(pdf.id)) {
            assertThat(pageCount).isEqualTo(3)
            assertThat(title).isEqualTo("Database Normalization Notes")
            assertThat(extractorVersion).isEqualTo(DocumentIndexer.EXTRACTOR_VERSION)
            assertThat(extractedAt).isEqualTo(clock.instant())
        }
        assertThat(index.docs.getValue(pptx.id).title).isEqualTo("Computer Networks")
    }

    @Test
    fun aScannedPdfWaitsForOcrWithItsPagesListed() = runTest {
        val scan = pending("scanned.pdf")
        val mixed = pending("mixed.pdf")

        val result = indexer().indexPending()

        assertThat(result.needOcr).isEqualTo(2)
        assertThat(index.status(scan)).isEqualTo(IndexStatus.NEEDS_OCR)
        assertThat(index.docs.getValue(scan.id).ocrPages).containsExactly(1, 2).inOrder()
        assertThat(index.docs.getValue(scan.id).hasTextLayer).isFalse()
        assertThat(index.docs.getValue(mixed.id).ocrPages).containsExactly(2)
        assertThat(index.docs.getValue(mixed.id).hasTextLayer).isTrue()
    }

    @Test
    fun aBrokenFileStaysFailedAndTheRestAreStillRead() = runTest {
        val broken = pending(name = "broken.pdf", bytes = "%PDF-1.4 truncated".toByteArray())
        val good = pending("notes.md")

        val result = indexer().indexPending()

        assertThat(result.failed).isEqualTo(1)
        assertThat(index.status(broken)).isEqualTo(IndexStatus.FAILED)
        assertThat(index.status(good)).isEqualTo(IndexStatus.TEXT)
        assertThat(index.docs).doesNotContainKey(broken.id)
    }

    @Test
    fun newestFilesAreReadFirst() = runTest {
        val old = pending("notes.md", name = "old.md", modified = 1_600_000_000)
        val new = pending("notes.md", name = "new.md", modified = 1_800_000_000)
        val order = mutableListOf<String>()
        val recording = object : Extractor by PlainTextExtractor() {
            override fun extract(source: DocumentSource): Extracted {
                order += source.file!!.name
                return PlainTextExtractor().extract(source)
            }
        }

        indexer(listOf(recording)).indexPending()

        assertThat(order).containsExactly(new.name, old.name).inOrder()
    }

    @Test
    fun aFileChangedWhileBeingReadIsReadAgainWithItsNewSize() = runTest {
        val file = pending("notes.md")
        index.rejectNextSave = true

        val result = indexer().indexPending()

        assertThat(result.changedMeanwhile).isEqualTo(1)
        assertThat(result.read).isEqualTo(1)
        assertThat(index.files.getValue(file.id).sizeBytes).isEqualTo(file.sizeBytes + 1)
        assertThat(index.status(file)).isEqualTo(IndexStatus.TEXT)
    }

    @Test
    fun stoppingMidwayLeavesTheRestPending() = runTest {
        val a = pending("notes.md", name = "a.md", modified = 2)
        val b = pending("notes.md", name = "b.md", modified = 1)
        var calls = 0

        indexer().indexPending(shouldStop = { calls++ >= 2 })

        assertThat(index.status(a)).isEqualTo(IndexStatus.TEXT)
        assertThat(index.status(b)).isEqualTo(IndexStatus.PENDING)
    }

    @Test
    fun cancellingWhileReadingPutsTheFileBackInTheQueue() = runTest {
        val file = pending("notes.md")
        val started = CompletableDeferred<Unit>()
        val blocking = object : Extractor by PlainTextExtractor() {
            override fun extract(source: DocumentSource): Extracted {
                started.complete(Unit)
                Thread.sleep(60_000) // interrupted by the cancellation
                error("not reached")
            }
        }
        val indexer = DocumentIndexer(index, listOf(blocking), { DocumentSource.of(File(it.path)) }, clock, kotlinx.coroutines.Dispatchers.IO)

        val job = async(kotlinx.coroutines.Dispatchers.Default) { indexer.indexPending() }
        started.await()
        job.cancel()
        job.join()

        assertThat(index.status(file)).isEqualTo(IndexStatus.PENDING)
    }
}

/** The TextIndex contract in memory: claim marks FAILED, save checks the claim. */
private class InMemoryTextIndex : TextIndex {
    // Concurrent: the cancellation test releases from another thread.
    val files = java.util.concurrent.ConcurrentHashMap<Long, FileItem>()
    val docs = HashMap<Long, DocText>()
    val chunks = HashMap<Long, List<TextChunk>>()
    var rejectNextSave = false

    fun status(file: FileItem) = files.getValue(file.id).indexStatus

    override suspend fun nextPending(limit: Int) = files.values
        .filter { it.indexStatus == IndexStatus.PENDING }
        .sortedByDescending { it.dateModified }
        .take(limit)

    override suspend fun claim(file: FileItem): Boolean {
        if (files[file.id]?.indexStatus != IndexStatus.PENDING) return false
        files[file.id] = file.copy(indexStatus = IndexStatus.FAILED)
        return true
    }

    override suspend fun release(file: FileItem) {
        if (files[file.id]?.indexStatus == IndexStatus.FAILED) files[file.id] = file.copy(indexStatus = IndexStatus.PENDING)
    }

    override suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus): Boolean {
        if (rejectNextSave) {
            rejectNextSave = false
            files[file.id] = file.copy(indexStatus = IndexStatus.PENDING, sizeBytes = file.sizeBytes + 1)
            return false
        }
        files[file.id] = file.copy(indexStatus = status)
        docs[file.id] = doc
        this.chunks[file.id] = chunks
        return true
    }

    override fun observeProgress(): Flow<IndexProgress> = flowOf(IndexProgress(emptyMap()))
    override fun observeIndexed(limit: Int): Flow<List<IndexedDoc>> = flowOf(emptyList())
    override suspend fun doc(fileId: Long) = docs[fileId]
    override suspend fun chunks(fileId: Long) = chunks[fileId].orEmpty()
}
