package app.tidyfox.extract

import app.tidyfox.core.db.DocLabel
import app.tidyfox.core.db.LabelInput
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleSource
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
        assertThat(index.docs.getValue(pptx.id).titleSource).isEqualTo(TitleSource.FIRST_SLIDE)
    }

    @Test
    fun withNoTitleInTheFileTheCardUsesTheCleanedFileName() = runTest {
        val scan = pending("scanned.pdf", name = "OS_unit_4 (2).pdf")

        indexer().indexPending()

        with(index.docs.getValue(scan.id)) {
            assertThat(title).isEqualTo("OS unit 4")
            assertThat(titleSource).isEqualTo(TitleSource.FILE_NAME)
        }
    }

    @Test
    fun filesReadByAnOlderExtractorAreReadAgain() = runTest {
        val file = pending("notes.md")
        index.files[file.id] = file.copy(indexStatus = IndexStatus.TEXT)
        index.docs[file.id] = DocText(
            pageCount = 1, ocrPages = emptyList(), title = "old", charCount = 3,
            extractorVersion = DocumentIndexer.EXTRACTOR_VERSION - 1, extractedAt = Instant.EPOCH, extractMillis = 1,
        )

        val result = indexer().indexPending()

        assertThat(result.read).isEqualTo(1)
        assertThat(index.docs.getValue(file.id).extractorVersion).isEqualTo(DocumentIndexer.EXTRACTOR_VERSION)
        assertThat(index.docs.getValue(file.id).title).isEqualTo("DBMS revision")
    }

    @Test
    fun aNewerOfficeReaderLeavesPdfsAlone() = runTest {
        val slides = pending("slides.pptx")
        val pdf = pending("mixed.pdf")
        for (file in listOf(slides, pdf)) {
            index.files[file.id] = file.copy(indexStatus = IndexStatus.TEXT)
            index.docs[file.id] = DocText(
                pageCount = 1, ocrPages = emptyList(), title = "old", charCount = 3,
                extractorVersion = DocumentIndexer.EXTRACTOR_VERSION, extractedAt = Instant.EPOCH, extractMillis = 1,
            )
        }

        indexer().indexPending()

        assertThat(index.docs.getValue(slides.id).extractorVersion).isEqualTo(DocumentIndexer.OFFICE_VERSION)
        assertThat(index.docs.getValue(pdf.id).title).isEqualTo("old")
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

        // A broken file is not tried again on the next run.
        indexer().indexPending()
        assertThat(index.status(broken)).isEqualTo(IndexStatus.FAILED)
    }

    @Test
    fun aReadCutShortByTheSystemIsReadAgainOnTheNextRun() = runTest {
        val notes = pending("notes.md")
        index.claim(notes) // the app was killed right after this

        indexer().indexPending()

        assertThat(index.status(notes)).isEqualTo(IndexStatus.TEXT)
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
internal class InMemoryTextIndex : TextIndex {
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

    /** Reads started and not finished, by file id. */
    val attempts = mutableMapOf<Long, Int>()

    override suspend fun claim(file: FileItem): Boolean {
        if (files[file.id]?.indexStatus != IndexStatus.PENDING) return false
        files[file.id] = file.copy(indexStatus = IndexStatus.FAILED)
        attempts[file.id] = (attempts[file.id] ?: 0) + 1
        return true
    }

    override suspend fun giveUp(file: FileItem) {
        attempts[file.id] = TextIndex.MAX_READ_ATTEMPTS
    }

    override suspend fun requeueInterrupted(): Int {
        val cut = files.values.filter { it.indexStatus == IndexStatus.FAILED && (attempts[it.id] ?: 0) < TextIndex.MAX_READ_ATTEMPTS }
        cut.forEach { files[it.id] = it.copy(indexStatus = IndexStatus.PENDING) }
        return cut.size
    }

    override suspend fun release(file: FileItem) {
        if (files[file.id]?.indexStatus == IndexStatus.FAILED) {
            files[file.id] = file.copy(indexStatus = IndexStatus.PENDING)
            attempts[file.id] = ((attempts[file.id] ?: 0) - 1).coerceAtLeast(0)
        }
    }

    override suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus): Boolean {
        if (rejectNextSave) {
            rejectNextSave = false
            files[file.id] = file.copy(indexStatus = IndexStatus.PENDING, sizeBytes = file.sizeBytes + 1)
            return false
        }
        files[file.id] = file.copy(indexStatus = status)
        attempts.remove(file.id)
        docs[file.id] = doc
        this.chunks[file.id] = chunks
        return true
    }

    private fun waitingForOcr() = files.values
        .filter { it.indexStatus == IndexStatus.NEEDS_OCR && (attempts[it.id] ?: 0) < TextIndex.MAX_READ_ATTEMPTS }

    override suspend fun nextNeedingOcr(limit: Int) = waitingForOcr().sortedByDescending { it.dateModified }.take(limit)

    override suspend fun needingOcrCount() = waitingForOcr().size

    override suspend fun claimOcr(file: FileItem): Boolean {
        if (files[file.id] != file || file !in waitingForOcr()) return false
        attempts[file.id] = (attempts[file.id] ?: 0) + 1
        return true
    }

    override suspend fun releaseOcr(file: FileItem) {
        attempts[file.id] = ((attempts[file.id] ?: 0) - 1).coerceAtLeast(0)
    }

    override suspend fun giveUpOcr(file: FileItem) {
        attempts[file.id] = TextIndex.MAX_READ_ATTEMPTS
    }

    override suspend fun saveOcr(file: FileItem, doc: DocText, chunks: List<TextChunk>): Boolean {
        if (files[file.id] != file) return false
        files[file.id] = file.copy(indexStatus = IndexStatus.DONE)
        attempts.remove(file.id)
        docs[file.id] = doc
        labels.remove(file.id)
        this.chunks[file.id] = chunks
        return true
    }

    override fun observeProgress(): Flow<IndexProgress> = flowOf(IndexProgress(emptyMap()))
    override fun observeIndexed(limit: Int): Flow<List<IndexedDoc>> = flowOf(emptyList())
    override fun observeDocuments(limit: Int): Flow<List<IndexedDoc>> = flowOf(emptyList())
    override fun observeFile(fileId: Long): Flow<IndexedDoc?> = flowOf(null)
    override suspend fun doc(fileId: Long) = docs[fileId]
    override suspend fun chunks(fileId: Long) = chunks[fileId].orEmpty()

    override suspend fun requeueOutdated(version: Int) = requeue { id -> docs.getValue(id).extractorVersion < version }

    override suspend fun requeueOutdated(version: Int, exts: Set<String>) =
        requeue { id -> docs.getValue(id).extractorVersion < version && files[id]?.ext in exts }

    private fun requeue(outdatedDoc: (Long) -> Boolean): Int {
        val outdated = docs.keys.filter(outdatedDoc)
            .filter { files[it]?.indexStatus in setOf(IndexStatus.TEXT, IndexStatus.NEEDS_OCR, IndexStatus.DONE) }
        outdated.forEach { id ->
            files[id] = files.getValue(id).copy(indexStatus = IndexStatus.PENDING)
            attempts.remove(id)
        }
        return outdated.size
    }

    val labels = HashMap<Long, DocLabel>()

    override suspend fun needsLabels() = docs.keys.any { labels[it]?.keyPhrases == null }

    override suspend fun labelInputs() = docs.entries.sortedBy { it.key }.map { (id, doc) ->
        LabelInput(id, files.getValue(id).name, doc.pageCount, doc.charCount, doc.titleCandidates)
    }

    override suspend fun saveLabels(labels: List<DocLabel>) {
        labels.forEach { this.labels[it.fileId] = it.copy(keyPhrases = it.keyPhrases ?: this.labels[it.fileId]?.keyPhrases) }
    }
}
