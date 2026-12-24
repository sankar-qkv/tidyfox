package app.tidyfox.extract

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.tidyfox.core.model.file.FileItem
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

/**
 * A small picture of a document's first page, for preview cards, and any PDF
 * page for search results. Read-only,
 * like the extractors.
 *
 * - PDF: page 1 drawn by Android's own PdfRenderer.
 * - PPTX and DOCX: Android cannot draw slides or Word pages, so this uses
 *   the preview picture Office saves inside the file (docProps/thumbnail),
 *   which PowerPoint writes by default. Files without one get no picture.
 * - Text and Markdown: no picture.
 *
 * Blocking; call it on an IO thread.
 */
class DocumentThumbnails internal constructor(private val context: Context) {

    /** Null when the file has no picture to show or cannot be read. */
    fun render(file: FileItem, widthPx: Int): Bitmap? = try {
        when (file.ext.lowercase()) {
            "pdf" -> pdfPage(file, 1, widthPx.coerceIn(MIN_PX, MAX_PX))
            "pptx", "docx" -> officePreview(file, widthPx)
            else -> null
        }
    } catch (_: Exception) {
        // Broken, encrypted, or gone since the scan: the card shows its type instead.
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** One 1-based page of a PDF; null for other types, which Android cannot draw. */
    fun renderPage(file: FileItem, page: Int, widthPx: Int): Bitmap? = try {
        if (file.ext.lowercase() == "pdf") pdfPage(file, page, widthPx.coerceIn(MIN_PX, MAX_PX)) else null
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun pdfPage(file: FileItem, number: Int, width: Int): Bitmap? = openDescriptor(file).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            if (number !in 1..renderer.pageCount) return null
            renderer.openPage(number - 1).use { page ->
                // Very tall pages (receipts, posters) are cut at twice the width rather than squeezed.
                val height = (width.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceIn(1, width * 2)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                val scale = width.toFloat() / page.width
                val matrix = android.graphics.Matrix().apply { setScale(scale, scale) }
                page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }

    private fun officePreview(file: FileItem, widthPx: Int): Bitmap? {
        val bytes = previewBytes(file) ?: return null
        if (bytes.size > MAX_PREVIEW_BYTES) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= widthPx) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /**
     * The saved preview picture's bytes. A real file is opened by its zip
     * directory, which jumps straight to the picture even in a 100 MB deck;
     * a picked-folder file can only be streamed.
     */
    private fun previewBytes(file: FileItem): ByteArray? {
        if (!file.isPickedFolderFile) {
            return ZipFile(File(file.path)).use { zip ->
                val entry = zip.entries().asSequence().firstOrNull { it.name.removePrefix("/").lowercase() in PREVIEW_NAMES }
                entry?.let { zip.getInputStream(it).use { input -> readAtMost(input, MAX_PREVIEW_BYTES + 1) } }
            }
        }
        return open(file).use { input ->
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }
                    .firstOrNull { it.name.removePrefix("/").lowercase() in PREVIEW_NAMES }
                    ?.let { readAtMost(zip, MAX_PREVIEW_BYTES + 1) }
            }
        }
    }

    private fun openDescriptor(file: FileItem): ParcelFileDescriptor =
        if (file.isPickedFolderFile) {
            context.contentResolver.openFileDescriptor(Uri.parse(file.path), "r") ?: throw FileNotFoundException(file.name)
        } else {
            ParcelFileDescriptor.open(File(file.path), ParcelFileDescriptor.MODE_READ_ONLY)
        }

    private fun open(file: FileItem): InputStream =
        if (file.isPickedFolderFile) {
            context.contentResolver.openInputStream(Uri.parse(file.path)) ?: throw FileNotFoundException(file.name)
        } else {
            File(file.path).inputStream()
        }

    private companion object {
        val PREVIEW_NAMES = setOf("docprops/thumbnail.jpeg", "docprops/thumbnail.jpg", "docprops/thumbnail.png")
        const val MAX_PREVIEW_BYTES = 4 * 1024 * 1024
        const val MIN_PX = 64
        const val MAX_PX = 1440
    }
}
