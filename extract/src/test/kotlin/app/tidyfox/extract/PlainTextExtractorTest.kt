package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlainTextExtractorTest {

    private val extractor = PlainTextExtractor()

    @Test
    fun markdownWithAByteOrderMarkSplitsAtFormFeedsAndHasATitle() {
        val result = extractor.extract(Fixtures.source("notes.md"))

        assertThat(result.pages).hasSize(2)
        assertThat(result.pages[0]).startsWith("# DBMS revision")
        assertThat(result.pages[0]).contains("नॉर्मलाइज़ेशन")
        assertThat(result.pages[1]).contains("Second page")
        assertThat(result.titleCandidates).containsExactly(TitleCandidate("DBMS revision", TitleSource.HEADING))
    }

    @Test
    fun textThatIsNotUtf8IsReadAsWindows1252() {
        val bytes = byteArrayOf('c'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte())

        assertThat(PlainTextExtractor.decode(bytes)).isEqualTo("café")
    }

    @Test
    fun utf16WithAMarkIsRead() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "notes".toByteArray(Charsets.UTF_16LE)

        assertThat(PlainTextExtractor.decode(bytes)).isEqualTo("notes")
    }

    @Test
    fun aPlainTextFileHasNoTitle() {
        val source = DocumentSource(file = null) { "# not markdown here".byteInputStream() }

        assertThat(extractor.extract(source).titleCandidates).isEmpty()
    }
}
