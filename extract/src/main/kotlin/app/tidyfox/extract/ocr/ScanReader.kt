package app.tidyfox.extract.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.extract.DocumentSource
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.max

/**
 * One line of recognized text, its height in pixels (big lines are
 * headings) and how sure the recognizer is of it, from 0 to 1.
 */
data class OcrLine(val text: String, val height: Int, val confidence: Float = 1f)

/** What OCR found on one page, line by line in reading order. */
data class OcrPage(val lines: List<OcrLine>) {
    val text: String get() = lines.joinToString("\n") { it.text }
}

/**
 * Reads the text in the pictures of scanned pages. Read-only, like the
 * extractors. Blocking and heavy; call it on a background thread, one file
 * at a time.
 */
interface ScanReader {
    /** OCR for the given 1-based [pages] of [file]; pages that cannot be read are left out. */
    fun read(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage>
}

/**
 * Draws each page with Android's PdfRenderer and reads it with ML Kit's
 * on-device text recognizer (bundled Latin model: nothing is downloaded and
 * nothing leaves the phone). Pages are drawn at most [MAX_SIDE_PX] on the
 * long side, enough for body text, and one bitmap is alive at a time.
 * Slides and Word pages go through [OfficePictureReader].
 */
internal class MlKitScanReader(
    private val context: Context,
    private val sourceOf: (FileItem) -> DocumentSource,
) : ScanReader {

    private val officePictures = OfficePictureReader(::recognizePicture)

    private val recognizer: TextRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override fun read(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage> =
        if (file.ext.lowercase() == "pdf") readPdf(file, pages, shouldStop) else officePictures.read(sourceOf(file), pages, shouldStop)

    private fun readPdf(file: FileItem, pages: List<Int>, shouldStop: () -> Boolean): Map<Int, OcrPage> {
        val result = LinkedHashMap<Int, OcrPage>()
        openDescriptor(file).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                for (number in pages) {
                    if (shouldStop()) break
                    if (number !in 1..renderer.pageCount) continue
                    val bitmap = renderer.openPage(number - 1).use(::draw)
                    try {
                        result[number] = recognize(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
        return result
    }

    private fun draw(page: PdfRenderer.Page): Bitmap {
        val longSide = max(page.width, page.height).coerceAtLeast(1)
        val scale = (MAX_SIDE_PX.toFloat() / longSide).coerceAtMost(MAX_SCALE)
        val width = (page.width * scale).toInt().coerceAtLeast(1)
        val height = (page.height * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // Scans are often transparent around the picture; OCR wants paper white.
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, Matrix().apply { setScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    private fun recognizePicture(bytes: ByteArray): OcrPage? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (minOf(options.outWidth, options.outHeight) < MIN_PICTURE_PX) return null
        // Halved until it is at most 1.5 times the size a page is drawn at, so no detail a page would show is lost.
        var sample = 1
        while (max(options.outWidth, options.outHeight) / sample > MAX_SIDE_PX * 3 / 2) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return try {
            recognize(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private fun recognize(bitmap: Bitmap): OcrPage {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
        val lines = text.textBlocks.flatMap { block ->
            block.lines.map { line -> OcrLine(line.text.trim(), line.boundingBox?.height() ?: 0, line.confidence) }
        }.filter { it.text.isNotEmpty() }
        return OcrPage(lines)
    }

    private fun openDescriptor(file: FileItem): ParcelFileDescriptor =
        if (file.isPickedFolderFile) {
            context.contentResolver.openFileDescriptor(Uri.parse(file.path), "r") ?: throw FileNotFoundException(file.name)
        } else {
            ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
        }

    private companion object {
        /** About 240 dpi for an A4 page: small print stays readable, memory stays near 16 MB. */
        const val MAX_SIDE_PX = 2000

        /** Smaller pictures are icons and bullets. */
        const val MIN_PICTURE_PX = 100

        /** Tiny pages (receipts, cropped photos) are enlarged at most 4x. */
        const val MAX_SCALE = 4f
    }
}
