package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class OfficeXmlExtractorTest {

    private val extractor = OfficeXmlExtractor()

    @Test
    fun slidesComeInPresentationOrderWithTheirNotes() {
        val result = extractor.extract(Fixtures.source("slides.pptx"))

        assertThat(result.pages).hasSize(2)
        assertThat(result.pages[0]).isEqualTo("Computer Networks\n\nUnit 3: The transport layer")
        assertThat(result.pages[1]).startsWith("TCP congestion control\n\nSlow start doubles the window each round trip\nCongestion avoidance")
        assertThat(result.pages[1]).endsWith("Mention the sawtooth graph in the exam")
        assertThat(result.titleCandidates).contains(TitleCandidate("Computer Networks", TitleSource.FIRST_SLIDE))
    }

    @Test
    fun slideNumbersOnTheNotesPageAreNotText() {
        val notesPage = extractor.extract(Fixtures.source("slides.pptx")).pages[1]

        assertThat(notesPage.lines().map { it.trim() }).doesNotContain("2")
    }

    @Test
    fun wordTextKeepsRunsWholeAndSplitsAtPageBreaks() {
        val result = extractor.extract(Fixtures.source("lab.docx"))

        assertThat(result.pages).hasSize(2)
        val first = result.pages[0]
        assertThat(first).contains("Functional requirements describe what the system does.")
        assertThat(first).contains("Name:\tRoll no:")
        assertThat(first).contains("Kept words")
        assertThat(first).doesNotContain("deleted words")
        assertThat(result.pages[1]).contains("Experiment 2")
        assertThat(result.pages[1]).contains("Expected result")
    }

    @Test
    fun aTextBoxWrittenTwiceIsReadOnce() {
        val text = extractor.extract(Fixtures.source("lab.docx")).pages.joinToString("\n")

        assertThat(Regex("Text box note").findAll(text).count()).isEqualTo(1)
    }

    @Test
    fun theTitleParagraphWinsOverAJunkDocumentTitle() {
        // The core title "Document1" is junk; the Title-styled paragraph is left.
        assertThat(extractor.extract(Fixtures.source("lab.docx")).titleCandidates)
            .containsExactly(TitleCandidate("Software Engineering Lab Record", TitleSource.HEADING))
    }

    @Test
    fun readsFromAStreamToo() {
        assertThat(extractor.extract(Fixtures.streamOnly("slides.pptx"))).isEqualTo(extractor.extract(Fixtures.source("slides.pptx")))
    }

    @Test
    fun aZipThatIsNotAnOfficeFileThrows() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { it.putNextEntry(ZipEntry("readme.txt")); it.write("hi".toByteArray()); it.closeEntry() }
        }.toByteArray()

        assertThrows(java.io.IOException::class.java) { extractor.extract(DocumentSource(null) { zip.inputStream() }) }
    }

    @Test
    fun relationshipTargetsResolveLikePaths() {
        assertThat(OfficeXmlExtractor.resolve("ppt/", "slides/slide1.xml")).isEqualTo("ppt/slides/slide1.xml")
        assertThat(OfficeXmlExtractor.resolve("ppt/slides/", "../notesSlides/n1.xml")).isEqualTo("ppt/notesSlides/n1.xml")
        assertThat(OfficeXmlExtractor.resolve("ppt/slides/", "/ppt/media/x.png")).isEqualTo("ppt/media/x.png")
    }
}
