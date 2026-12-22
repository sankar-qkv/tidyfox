package app.tidyfox.extract.ocr

import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.extract.InMemoryTextIndex
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
class OcrIndexerTest {

    private val index = InMemoryTextIndex()
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC)

    /** Pretends to OCR: every page reads as [pages] says; [failOn] throws, [stopAfter] stops early. */
    private class FakeReader(
        val pages: Map<Int, OcrPage>,
        val failOn: Int? = null,
    ) : ScanReader {
        val asked = ArrayList<List<Int>>()

        override fun read(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage> {
            asked += pages
            val result = LinkedHashMap<Int, OcrPage>()
            for (number in pages) {
                if (shouldStop()) break
                if (number == failOn) error("broken page")
                this.pages[number]?.let { result[number] = it }
            }
            return result
        }
    }

    private fun page(vararg lines: Pair<String, Int>) = OcrPage(lines.map { (text, height) -> OcrLine(text, height) })

    private val coverPage = page(
        "Digital Assignment 2" to 90,
        "Computer Networks" to 40,
        "Submitted by Asha on 12 March 2026, for the course" to 30,
        "of Computer Networks in the CSE department" to 30,
    )
    private val bodyPage = page("Congestion control limits the sending rate when the network is busy" to 30)

    private fun scanned(id: Long, pageCount: Int, ocrPages: List<Int>, modified: Long = 1_700_000_000): FileItem {
        val file = FileItem(
            id = id, path = "/s/scan$id.pdf", name = "DOC-20260826-WA00$id.pdf", ext = "pdf", folder = "s",
            sizeBytes = 100, dateModified = Instant.ofEpochSecond(modified), indexStatus = IndexStatus.NEEDS_OCR,
        )
        index.files[id] = file
        index.docs[id] = DocText(
            pageCount = pageCount, ocrPages = ocrPages, title = "DOC-20260826-WA00$id", titleSource = TitleSource.FILE_NAME,
            charCount = 0, extractorVersion = 2, extractedAt = Instant.EPOCH, extractMillis = 5,
        )
        return file
    }

    private fun indexer(reader: ScanReader) = OcrIndexer(index, reader, clock, UnconfinedTestDispatcher())

    @Test
    fun scannedPagesBecomeTextAndTheFileIsDone() = runTest {
        val file = scanned(1, pageCount = 3, ocrPages = listOf(1, 2))
        index.chunks[1] = listOf(TextChunk(3, 0, "References: Tanenbaum, Computer Networks", 8))

        assertThat(indexer(FakeReader(mapOf(1 to coverPage, 2 to bodyPage))).readScans()).isEqualTo(1)

        assertThat(index.status(file)).isEqualTo(IndexStatus.DONE)
        val chunks = index.chunks.getValue(1)
        assertThat(chunks.map { it.page }.distinct()).containsExactly(1, 2, 3).inOrder()
        assertThat(chunks.first { it.page == 2 }.text).contains("Congestion control")
        assertThat(chunks.first { it.page == 3 }.text).contains("Tanenbaum")
        assertThat(index.docs.getValue(1).charCount).isGreaterThan(100)
    }

    @Test
    fun theTallestLinesOfAScannedCoverAreATitleCandidate() = runTest {
        scanned(1, pageCount = 2, ocrPages = listOf(1, 2))

        indexer(FakeReader(mapOf(1 to coverPage, 2 to bodyPage))).readScans()

        val doc = index.docs.getValue(1)
        assertThat(doc.titleCandidates.map { it.text to it.source }).contains("Digital Assignment 2" to TitleSource.LARGEST_TEXT)
        assertThat(doc.title).isEqualTo("Digital Assignment 2")
    }

    @Test
    fun aDoubtfullyReadHeadingIsNoTitle() {
        val messy = OcrPage(
            listOf(
                OcrLine("Back Trockin", 90, confidence = 0.55f),
                OcrLine("Backtracking finds every solution by trying each choice in turn", 30, confidence = 0.92f),
                OcrLine("and undoing it when the choice leads nowhere", 30, confidence = 0.9f),
            ),
        )

        assertThat(OcrIndexer.ocrTitle(messy)).isEmpty()
        assertThat(OcrIndexer.ocrTitle(coverPage).single().text).isEqualTo("Digital Assignment 2")
    }

    @Test
    fun aSlidesTypedTextStaysAboveWhatItsPictureSays() = runTest {
        val slide = scanned(1, pageCount = 1, ocrPages = listOf(1)).copy(ext = "pptx", name = "deck.pptx")
        index.files[1] = slide
        index.chunks[1] = listOf(TextChunk(1, 0, "OSI layers", 2))

        indexer(FakeReader(mapOf(1 to coverPage))).readScans()

        val text = index.chunks.getValue(1).joinToString("\n") { it.text }
        assertThat(text).startsWith("OSI layers")
        assertThat(text).contains("Computer Networks")
        assertThat(index.docs.getValue(1).titleCandidates).isEmpty()
    }

    @Test
    fun onlyTheFirstTwentyScannedPagesAreRead() = runTest {
        scanned(1, pageCount = 50, ocrPages = (1..50).toList())
        val reader = FakeReader(emptyMap())

        indexer(reader).readScans()

        assertThat(reader.asked.single()).isEqualTo((1..OcrIndexer.MAX_PAGES_PER_FILE).toList())
    }

    @Test
    fun newestScansAreReadFirst() = runTest {
        scanned(1, 1, listOf(1), modified = 1_000)
        scanned(2, 1, listOf(1), modified = 2_000)
        val order = ArrayList<Long>()
        val reader = object : ScanReader {
            override fun read(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage> {
                order += file.id
                return mapOf(1 to bodyPage)
            }
        }

        indexer(reader).readScans()

        assertThat(order).containsExactly(2L, 1L).inOrder()
    }

    @Test
    fun aPageThatBreaksOcrIsGivenUpOnAndTheRestGoOn() = runTest {
        val broken = scanned(1, 1, listOf(1), modified = 2_000)
        val fine = scanned(2, 1, listOf(1), modified = 1_000)

        indexer(FakeReader(mapOf(1 to bodyPage), failOn = 1).let { failing ->
            object : ScanReader {
                override fun read(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean) =
                    if (file.id == 1L) failing.read(file, pages, shouldStop) else mapOf(1 to bodyPage)
            }
        }).readScans()

        assertThat(index.status(broken)).isEqualTo(IndexStatus.NEEDS_OCR)
        assertThat(index.attempts[1]).isEqualTo(TextIndex.MAX_READ_ATTEMPTS)
        assertThat(index.needingOcrCount()).isEqualTo(0)
        assertThat(index.status(fine)).isEqualTo(IndexStatus.DONE)
    }

    @Test
    fun beingStoppedMidFileSavesNothingAndCostsNoAttempt() = runTest {
        val file = scanned(1, 3, listOf(1, 2, 3))
        var calls = 0

        indexer(FakeReader(mapOf(1 to coverPage, 2 to bodyPage, 3 to bodyPage))).readOne(file) { calls++ >= 1 }

        assertThat(index.status(file)).isEqualTo(IndexStatus.NEEDS_OCR)
        assertThat(index.attempts[1] ?: 0).isEqualTo(0)
        assertThat(index.chunks[1]).isNull()
    }

    @Test
    fun aDoneFileNeedsItsLabelsPickedAgain() = runTest {
        scanned(1, 1, listOf(1))

        indexer(FakeReader(mapOf(1 to bodyPage))).readScans()

        assertThat(index.needsLabels()).isTrue()
    }
}
