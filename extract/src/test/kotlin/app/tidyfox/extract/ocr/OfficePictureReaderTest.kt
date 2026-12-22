package app.tidyfox.extract.ocr

import app.tidyfox.extract.DocumentSource
import app.tidyfox.extract.OfficeXmlExtractor
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class OfficePictureReaderTest {

    private val read = ArrayList<String>()

    /** Each fake picture's bytes are the text it "shows". */
    private val reader = OfficePictureReader { bytes ->
        val text = String(bytes)
        read += text
        if (text == "broken") null else OcrPage(listOf(OcrLine(text, 20)))
    }

    private fun office(vararg parts: Pair<String, String>): DocumentSource {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                for ((name, content) in parts) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content.toByteArray())
                    zip.closeEntry()
                }
            }
        }.toByteArray()
        return DocumentSource(null) { bytes.inputStream() }
    }

    private fun rels(vararg targets: Pair<String, String>) = targets.joinToString("", "<Relationships>", "</Relationships>") { (id, target) ->
        """<Relationship Id="$id" Type="x/image" Target="$target"/>"""
    }

    private fun slide(text: String, vararg pictures: String) =
        """<sld xmlns:r="r"><sp><t>$text</t></sp>${pictures.joinToString("") { """<pic><blip r:embed="$it"/></pic>""" }}</sld>"""

    private val longText = "The transport layer moves segments between two hosts"

    private val deck = office(
        "ppt/presentation.xml" to "<presentation/>",
        "ppt/slides/slide1.xml" to slide("", "a", "b"),
        "ppt/slides/_rels/slide1.xml.rels" to rels("a" to "../media/one.png", "b" to "../media/two.JPG"),
        "ppt/slides/slide2.xml" to slide(longText, "a"),
        "ppt/slides/_rels/slide2.xml.rels" to rels("a" to "../media/unread.png"),
        "ppt/slides/slide3.xml" to slide("Fig. 2", "a", "b"),
        "ppt/slides/_rels/slide3.xml.rels" to rels("a" to "../media/one.png", "b" to "../media/drawing.emf"),
        "ppt/slides/slide4.xml" to slide(""),
        "ppt/media/two.JPG" to "second picture",
        "ppt/media/one.png" to "first picture",
        "ppt/media/unread.png" to "not needed",
        "ppt/media/drawing.emf" to "not decodable",
    )

    @Test
    fun slidesWithPicturesAndHardlyAnyTextWaitForOcr() {
        assertThat(OfficeXmlExtractor().extract(deck).needsOcrPages).containsExactly(1, 3).inOrder()
    }

    @Test
    fun picturesAreReadOnceInSlideOrder() {
        val pages = reader.read(deck, listOf(1, 3)) { false }

        assertThat(pages.getValue(1).text).isEqualTo("first picture\nsecond picture")
        assertThat(pages.getValue(3).text).isEqualTo("first picture")
        assertThat(read).containsExactly("first picture", "second picture")
    }

    @Test
    fun beingStoppedReturnsNoHalfReadPages() {
        assertThat(reader.read(deck, listOf(1, 3)) { read.isNotEmpty() }).isEmpty()
    }

    @Test
    fun wordPicturesBelongToThePageTheyAreOn() {
        val doc = office(
            "word/document.xml" to """<document xmlns:r="r"><p><r><t>$longText</t></r></p>
                <p><r><lastRenderedPageBreak/><blip r:embed="a"/></r></p>
                <p><r><lastRenderedPageBreak/><blip r:embed="b"/></r></p></document>""",
            "word/_rels/document.xml.rels" to rels("a" to "media/a.png", "b" to "media/b.png"),
            "word/media/a.png" to "page two",
            "word/media/b.png" to "broken",
        )

        val extracted = OfficeXmlExtractor().extract(doc)
        assertThat(extracted.pages).hasSize(3)
        assertThat(extracted.needsOcrPages).containsExactly(2, 3).inOrder()

        val pages = reader.read(doc, extracted.needsOcrPages) { false }
        assertThat(pages.getValue(2).text).isEqualTo("page two")
        assertThat(pages.getValue(3).text).isEmpty()
    }
}
