package app.tidyfox.extract.ocr

import app.tidyfox.extract.DocumentSource
import app.tidyfox.extract.OfficeXmlExtractor
import app.tidyfox.extract.readAtMost
import java.util.zip.ZipInputStream

/**
 * OCR for PPTX and DOCX. Android cannot draw a slide or a Word page, so this
 * reads the pictures placed on it instead, straight out of the zip.
 *
 * One picture is in memory at a time, and a picture used on several slides
 * is read once. [recognize] returns null for bytes that are not a picture
 * worth reading (a broken file, an icon).
 */
internal class OfficePictureReader(private val recognize: (ByteArray) -> OcrPage?) {

    /** Every page in [pages], blank if its pictures hold no text; empty if stopped before the end. */
    fun read(source: DocumentSource, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage> {
        val all = OfficeXmlExtractor().pictures(source)
        val byPage = pages.associateWith { all.getOrNull(it - 1).orEmpty().take(MAX_PICTURES_PER_PAGE) }
        val waiting = byPage.values.flatten().toHashSet()
        val found = HashMap<String, OcrPage>()
        ZipInputStream(source.open().buffered()).use { zip ->
            while (waiting.isNotEmpty()) {
                if (shouldStop()) return emptyMap()
                val entry = zip.nextEntry ?: break
                val name = entry.name.removePrefix("/")
                if (!waiting.remove(name)) continue
                val bytes = readAtMost(zip, MAX_PICTURE_BYTES + 1)
                if (bytes.size <= MAX_PICTURE_BYTES) recognize(bytes)?.let { found[name] = it }
            }
        }
        return byPage.mapValues { (_, names) -> OcrPage(names.flatMap { found[it]?.lines.orEmpty() }) }
    }

    private companion object {
        /** A page of thumbnails is not a scan. */
        const val MAX_PICTURES_PER_PAGE = 5
        const val MAX_PICTURE_BYTES = 32 * 1024 * 1024
    }
}
