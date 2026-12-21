package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PdfTextExtractorTest {

    private val extractor = PdfTextExtractor(initialize = { PDFBoxResourceLoader.init(RuntimeEnvironment.getApplication()) })

    @Test
    fun readsEveryPageOfATextPdfInOrder() {
        val result = extractor.extract(Fixtures.source("text.pdf"))

        assertThat(result.pageCount).isEqualTo(3)
        assertThat(result.pages[0]).contains("Database Management Systems")
        assertThat(result.pages[1]).contains("Second normal form")
        assertThat(result.pages[2]).contains("BCNF is a stricter version of 3NF")
        assertThat(result.needsOcrPages).isEmpty()
        // Every line is the same size, so only the title property is a candidate.
        assertThat(result.titleCandidates).containsExactly(TitleCandidate("Database Normalization Notes", TitleSource.METADATA))
    }

    @Test
    fun marksEveryPageOfAScanForOcr() {
        val result = extractor.extract(Fixtures.source("scanned.pdf"))

        assertThat(result.pageCount).isEqualTo(2)
        assertThat(result.needsOcrPages).containsExactly(1, 2).inOrder()
        assertThat(result.titleCandidates).isEmpty()
    }

    @Test
    fun marksOnlyTheScannedPageOfAMixedPdfAndRejectsAJunkTitle() {
        val result = extractor.extract(Fixtures.source("mixed.pdf"))

        assertThat(result.needsOcrPages).containsExactly(2)
        assertThat(result.pages[0]).contains("Functional dependencies")
        // "Microsoft Word - notes.docx" says nothing about the document.
        assertThat(result.titleCandidates).isEmpty()
    }

    @Test
    fun theLargestTextOnPageOneIsATitleEvenWhenItWraps() {
        val result = extractor.extract(Fixtures.source("heading.pdf"))

        assertThat(result.titleCandidates)
            .containsExactly(TitleCandidate("Operating Systems Process Scheduling", TitleSource.LARGEST_TEXT))
    }

    @Test
    fun readsAPickedFolderDocumentFromItsStream() {
        val fromStream = extractor.extract(Fixtures.streamOnly("text.pdf"))

        assertThat(fromStream).isEqualTo(extractor.extract(Fixtures.source("text.pdf")))
    }

    @Test
    fun aBrokenPdfThrows() {
        val garbage = DocumentSource(file = null) { "not a pdf at all".byteInputStream() }

        assertThrows(Exception::class.java) { extractor.extract(garbage) }
    }

    @Test
    fun aPageNeedsOcrBelowThirtyLettersOrDigits() {
        assertThat(PdfTextExtractor.looksScanned("  12 \n -- \n")).isTrue()
        assertThat(PdfTextExtractor.looksScanned("a".repeat(29))).isTrue()
        assertThat(PdfTextExtractor.looksScanned("a".repeat(30))).isFalse()
    }
}
