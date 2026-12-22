package app.tidyfox.extract

import android.util.Xml
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import org.xmlpull.v1.XmlPullParser
import java.util.zip.ZipInputStream

/**
 * PPTX and DOCX, read as what they are: zip files of XML. No Apache POI: it
 * is large, slow to start on Android, and needs far more memory than reading
 * the few XML parts that hold the text.
 *
 * - PPTX: one page per slide, in the order the presentation lists them (not
 *   the file numbering, which goes stale when slides are moved), followed by
 *   that slide's speaker notes. Title candidates: the document properties'
 *   title, then the first slide's title.
 * - DOCX: paragraphs in order, a new page at each page break Word recorded.
 *   Title candidates: the document properties' title, then the first
 *   paragraph in the "Title" style.
 *
 * Pages with almost no text but a picture (screenshots, photographed notes)
 * are marked for OCR; [pictures] says which pictures belong to which page.
 *
 * Only the XML parts are unpacked, each capped at [MAX_PART_BYTES], so a zip
 * bomb or a deck full of video cannot exhaust memory.
 */
internal class OfficeXmlExtractor : Extractor {

    override fun supports(ext: String) = ext.lowercase() in setOf("pptx", "docx")

    override fun extract(source: DocumentSource): Extracted = read(source).let { office ->
        office.extracted.copy(
            needsOcrPages = office.extracted.pages.indices
                .filter { office.pictures[it].isNotEmpty() && PdfTextExtractor.looksScanned(office.extracted.pages[it]) }
                .map { it + 1 },
        )
    }

    /** The zip paths of the pictures on each page, in document order. Only kinds Android can decode. */
    fun pictures(source: DocumentSource): List<List<String>> = read(source).pictures

    /** [pictures] has one entry per page of [extracted]. */
    private class Office(val extracted: Extracted, val pictures: List<List<String>>)

    private fun read(source: DocumentSource): Office {
        val parts = readParts(source)
        return when {
            "word/document.xml" in parts -> docx(parts)
            "ppt/presentation.xml" in parts -> pptx(parts)
            else -> throw java.io.IOException("Not a Word or PowerPoint file")
        }
    }

    // ---- Zip -------------------------------------------------------------

    private fun readParts(source: DocumentSource): Map<String, ByteArray> {
        val parts = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(source.open().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.removePrefix("/")
                if (entry.isDirectory || !wanted(name)) continue
                val bytes = readAtMost(zip, MAX_PART_BYTES + 1)
                if (bytes.size > MAX_PART_BYTES) throw TooLargeException("$name is over $MAX_PART_BYTES bytes")
                total += bytes.size
                if (total > MAX_TOTAL_BYTES) throw TooLargeException("XML parts over $MAX_TOTAL_BYTES bytes")
                parts[name] = bytes
            }
        }
        return parts
    }

    private fun wanted(name: String) = name == "word/document.xml" ||
        name == "word/_rels/document.xml.rels" ||
        name == "docProps/core.xml" ||
        name == "ppt/presentation.xml" ||
        name == "ppt/_rels/presentation.xml.rels" ||
        (name.startsWith("ppt/slides/") && name.endsWith(".xml")) ||
        (name.startsWith("ppt/slides/_rels/") && name.endsWith(".rels")) ||
        (name.startsWith("ppt/notesSlides/") && name.endsWith(".xml") && !name.contains("/_rels/"))

    // ---- PPTX ------------------------------------------------------------

    private fun pptx(parts: Map<String, ByteArray>): Office {
        val slides = slideOrder(parts)
        var title: String? = null
        val pictures = ArrayList<List<String>>()
        val pages = slides.map { slidePath ->
            val slide = readShapes(parts.getValue(slidePath))
            pictures += picturePaths(slide.pictureIds, slideRelationships(slidePath, parts))
            if (title == null) title = slide.title
            val notes = notesFor(slidePath, parts)?.let { readShapes(it).bodyText }
            listOfNotNull(slide.allText.ifBlank { null }, notes?.ifBlank { null }).joinToString("\n\n")
        }
        val titles = candidates(coreTitle(parts) to TitleSource.METADATA, title to TitleSource.FIRST_SLIDE)
        return Office(Extracted(pages = pages, titleCandidates = titles), pictures)
    }

    /** Slide part paths in presentation order; falls back to file numbering if the list is missing. */
    private fun slideOrder(parts: Map<String, ByteArray>): List<String> {
        val rels = parts["ppt/_rels/presentation.xml.rels"]?.let { relationships(it, base = "ppt/") }.orEmpty()
        val ordered = parts["ppt/presentation.xml"]?.let { xml ->
            val ids = ArrayList<String>()
            parse(xml) { p -> if (p.eventType == XmlPullParser.START_TAG && p.name == "sldId") relId(p)?.let(ids::add) }
            ids.mapNotNull { rels[it]?.target }.filter { it in parts }
        }.orEmpty()
        if (ordered.isNotEmpty()) return ordered
        return parts.keys.filter { SLIDE_FILE.matches(it) }
            .sortedBy { SLIDE_FILE.find(it)!!.groupValues[1].toInt() }
    }

    private fun notesFor(slidePath: String, parts: Map<String, ByteArray>): ByteArray? {
        val notes = slideRelationships(slidePath, parts).values.firstOrNull { it.type.endsWith("/notesSlide") } ?: return null
        return parts[notes.target]
    }

    private fun slideRelationships(slidePath: String, parts: Map<String, ByteArray>): Map<String, Relationship> {
        val relsPath = slidePath.replaceAfterLast('/', "_rels/" + slidePath.substringAfterLast('/') + ".rels")
        return parts[relsPath]?.let { relationships(it, base = slidePath.substringBeforeLast('/') + "/") }.orEmpty()
    }

    private class Shapes(val allText: String, val bodyText: String, val title: String?, val pictureIds: List<String>)

    /**
     * Text of every shape on a slide (or notes page). Text in fields (slide
     * numbers, dates) is left out. [Shapes.bodyText] keeps only body
     * placeholders, which on a notes page are the notes themselves.
     */
    private fun readShapes(xml: ByteArray): Shapes {
        val all = StringBuilder()
        val body = StringBuilder()
        var title: String? = null
        val pictureIds = ArrayList<String>()
        val shape = StringBuilder()
        var placeholder: String? = null
        var inShape = false
        var fieldDepth = 0
        var inText = false
        parse(xml) { p ->
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "sp" -> {
                        inShape = true
                        placeholder = null
                        shape.setLength(0)
                    }
                    "ph" -> if (inShape) placeholder = p.getAttributeValue(null, "type") ?: "body"
                    "fld" -> fieldDepth++
                    "t" -> inText = fieldDepth == 0
                    "br" -> shape.append('\n')
                    "blip" -> attribute(p, "embed")?.let(pictureIds::add)
                }
                XmlPullParser.TEXT -> if (inText) shape.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inText = false
                    "fld" -> fieldDepth--
                    "p" -> if (inShape && shape.isNotEmpty() && shape.last() != '\n') shape.append('\n')
                    "sp" -> {
                        inShape = false
                        val text = shape.toString().trim()
                        if (text.isNotEmpty()) {
                            all.append(text).append("\n\n")
                            if (placeholder == "body") body.append(text).append("\n\n")
                            if (title == null && TITLE_PLACEHOLDERS.contains(placeholder.orEmpty())) title = text
                        }
                    }
                }
            }
        }
        return Shapes(all.toString().trim(), body.toString().trim(), title, pictureIds)
    }

    // ---- DOCX ------------------------------------------------------------

    private fun docx(parts: Map<String, ByteArray>): Office {
        val pages = ArrayList<String>()
        val page = StringBuilder()
        val pictureIds = ArrayList<List<String>>()
        var onThisPage = ArrayList<String>()
        // A stack, because a text box holds paragraphs inside a paragraph.
        val paragraphs = ArrayDeque<Paragraph>()
        var styledTitle: String? = null
        var inText = false
        fun newPage() {
            pages += page.toString()
            page.setLength(0)
            pictureIds += onThisPage
            onThisPage = ArrayList()
        }
        fun flushCurrent() {
            paragraphs.lastOrNull()?.let { page.append(it.text); it.text.setLength(0) }
        }
        parse(parts.getValue("word/document.xml")) { p ->
            val current = paragraphs.lastOrNull()?.text
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "p" -> paragraphs.addLast(Paragraph())
                    "pStyle" -> paragraphs.lastOrNull()?.style = attribute(p, "val")
                    "t" -> inText = true
                    "tab" -> current?.append('\t')
                    "cr" -> current?.append('\n')
                    "blip" -> attribute(p, "embed")?.let { onThisPage += it }
                    "br" -> if (attribute(p, "type") == "page") {
                        flushCurrent()
                        page.append('\n')
                        newPage()
                    } else {
                        current?.append('\n')
                    }
                    "lastRenderedPageBreak" -> if (page.isNotBlank() || current?.isNotBlank() == true || onThisPage.isNotEmpty()) {
                        flushCurrent()
                        newPage()
                    }
                }
                XmlPullParser.TEXT -> if (inText) current?.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "t" -> inText = false
                    "p" -> paragraphs.removeLastOrNull()?.let { done ->
                        if (styledTitle == null && done.style.equals("Title", ignoreCase = true)) styledTitle = done.text.toString()
                        page.append(done.text).append('\n')
                    }
                }
            }
        }
        newPage()
        // A trailing break leaves an empty last page; it is not a page a reader would count.
        while (pages.size > 1 && pages.last().isBlank() && pictureIds.last().isEmpty()) {
            pages.removeAt(pages.lastIndex)
            pictureIds.removeAt(pictureIds.lastIndex)
        }
        val rels = parts["word/_rels/document.xml.rels"]?.let { relationships(it, base = "word/") }.orEmpty()
        val titles = candidates(coreTitle(parts) to TitleSource.METADATA, styledTitle to TitleSource.HEADING)
        return Office(Extracted(pages = pages, titleCandidates = titles), pictureIds.map { picturePaths(it, rels) })
    }

    private class Paragraph(val text: StringBuilder = StringBuilder(), var style: String? = null)

    // ---- Shared ----------------------------------------------------------

    private fun coreTitle(parts: Map<String, ByteArray>): String? {
        val xml = parts["docProps/core.xml"] ?: return null
        val title = StringBuilder()
        var inTitle = false
        parse(xml) { p ->
            when (p.eventType) {
                XmlPullParser.START_TAG -> inTitle = p.name == "title"
                XmlPullParser.TEXT -> if (inTitle) title.append(p.text)
                XmlPullParser.END_TAG -> inTitle = false
            }
        }
        return title.toString().ifBlank { null }
    }

    private fun picturePaths(ids: List<String>, rels: Map<String, Relationship>): List<String> =
        ids.mapNotNull { rels[it]?.target }.filter { it.substringAfterLast('.').lowercase() in PICTURE_TYPES }.distinct()

    private class Relationship(val target: String, val type: String)

    /** Relationship id to its part path, resolved against [base] ("ppt/" or "ppt/slides/"). */
    private fun relationships(xml: ByteArray, base: String): Map<String, Relationship> {
        val rels = HashMap<String, Relationship>()
        parse(xml) { p ->
            if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
                val id = p.getAttributeValue(null, "Id")
                val target = p.getAttributeValue(null, "Target")
                if (id != null && target != null && p.getAttributeValue(null, "TargetMode") != "External") {
                    rels[id] = Relationship(resolve(base, target), p.getAttributeValue(null, "Type").orEmpty())
                }
            }
        }
        return rels
    }

    /** The r:id attribute of a slide id: an "id" attribute in a namespace (the plain "id" is a number). */
    private fun relId(p: XmlPullParser): String? = (0 until p.attributeCount)
        .firstOrNull { p.getAttributeName(it) == "id" && p.getAttributeNamespace(it).isNotEmpty() }
        ?.let(p::getAttributeValue)

    /** An attribute by local name, whatever its namespace (w:val, w:type). */
    private fun attribute(p: XmlPullParser, name: String): String? = (0 until p.attributeCount)
        .firstOrNull { p.getAttributeName(it) == name }
        ?.let(p::getAttributeValue)

    /**
     * Streams [xml] to [onEvent], leaving out every `Fallback` element: Office
     * writes some content twice (a modern version and a fallback for old
     * readers), and reading both would double the text.
     */
    private inline fun parse(xml: ByteArray, onEvent: (XmlPullParser) -> Unit) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.inputStream(), null)
        var skipDepth = 0
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && (skipDepth > 0 || parser.name == "Fallback")) {
                skipDepth++
                continue
            }
            if (skipDepth > 0) {
                if (parser.eventType == XmlPullParser.END_TAG) skipDepth--
                continue
            }
            onEvent(parser)
        }
    }

    companion object {
        const val MAX_PART_BYTES = 32 * 1024 * 1024
        const val MAX_TOTAL_BYTES = 128L * 1024 * 1024
        private val SLIDE_FILE = Regex("""^ppt/slides/slide(\d+)\.xml$""")

        /** Not EMF or WMF: Windows drawings Android cannot decode. */
        private val PICTURE_TYPES = setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
        private val TITLE_PLACEHOLDERS = setOf("title", "ctrTitle")

        /** "slides/slide1.xml" against "ppt/" is "ppt/slides/slide1.xml"; "../notesSlides/n.xml" climbs up; "/ppt/x" is absolute. */
        internal fun resolve(base: String, target: String): String {
            if (target.startsWith("/")) return target.removePrefix("/")
            val segments = base.trimEnd('/').split('/').filter { it.isNotEmpty() }.toMutableList()
            for (part in target.split('/')) {
                when (part) {
                    "", "." -> Unit
                    ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                    else -> segments += part
                }
            }
            return segments.joinToString("/")
        }
    }
}
