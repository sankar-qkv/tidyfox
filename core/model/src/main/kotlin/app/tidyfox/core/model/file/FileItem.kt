package app.tidyfox.core.model.file

import java.time.Instant

/**
 * One file in shared storage, as the scanner last saw it.
 *
 * [path] is an absolute path when Tidyfox has all-files access. Files found
 * through a folder the user picked (the Storage Access Framework fallback)
 * have a `content://` document URI there instead; those are read-only in
 * v1.0, see [isPickedFolderFile].
 *
 * [dateModified] is when the file's contents last changed, truncated to whole
 * seconds. Android does not record when a file was opened, so nothing in the
 * app may claim to know that.
 */
data class FileItem(
    val id: Long,
    val path: String,
    val name: String,
    val ext: String,
    val folder: String,
    val sizeBytes: Long,
    val dateModified: Instant,
    val contentHash: String? = null,
    val indexStatus: IndexStatus,
    val isFavorite: Boolean = false,
    val isArchived: Boolean = false,
    val isTrashed: Boolean = false,
) {
    val kind: FileKind get() = FileKind.of(ext)

    /** True for files reached through a picked folder rather than a real path. */
    val isPickedFolderFile: Boolean get() = path.startsWith(CONTENT_SCHEME)

    companion object {
        const val CONTENT_SCHEME = "content://"
    }
}

/**
 * Where a file stands in the text index.
 * - [PENDING]: waiting for extraction (new, or changed since it was read).
 * - [TEXT]: text extracted; nothing left to do until embeddings arrive.
 * - [NEEDS_OCR]: some pages have no text layer and wait for OCR.
 * - [DONE]: fully indexed.
 * - [FAILED]: the file could not be read; retried when it changes.
 * - [SKIPPED]: a type with no extractor (images, legacy .ppt/.doc, archives);
 *   listed by name and size only. Kept apart from PENDING so the
 *   indexing queue never counts files it will never read.
 */
enum class IndexStatus { PENDING, TEXT, NEEDS_OCR, DONE, FAILED, SKIPPED }

/** The four groups the storage overview shows. */
enum class FileKind {
    PDF,
    SLIDES,
    DOCUMENT,
    OTHER,
    ;

    companion object {
        private val slides = setOf("pptx", "ppt", "odp", "key", "pps", "ppsx")
        private val documents = setOf("docx", "doc", "odt", "rtf", "txt", "md", "markdown", "pages")

        fun of(ext: String): FileKind = when (ext.lowercase()) {
            "pdf" -> PDF
            in slides -> SLIDES
            in documents -> DOCUMENT
            else -> OTHER
        }
    }
}

/** Extensions Tidyfox can read text from (Phase 3); everything else is [IndexStatus.SKIPPED]. */
object Extractable {
    val extensions: Set<String> = setOf("pdf", "pptx", "docx", "txt", "md", "markdown")

    fun initialStatus(ext: String): IndexStatus =
        if (ext.lowercase() in extensions) IndexStatus.PENDING else IndexStatus.SKIPPED
}

/**
 * A file as a scan found it on disk or in a picked folder: what the scanner
 * compares with the index to decide what is new, changed or gone.
 */
data class FileStamp(
    val path: String,
    val name: String,
    val ext: String,
    val folder: String,
    val sizeBytes: Long,
    val dateModified: Instant,
)

/** Count and size of the live files of one [kind]. */
data class KindTotal(val kind: FileKind, val fileCount: Int, val totalBytes: Long)

/** Splits "Notes.Final.PDF" into its lower-case extension "pdf"; "" when there is none. */
fun extensionOf(name: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot <= 0 || dot == name.length - 1) "" else name.substring(dot + 1).lowercase()
}

/**
 * Folders that belong to the system or to other apps. The scanner never lists
 * them and the actions module never touches anything inside them. Paths are
 * relative to a storage volume's root and compared without case, because
 * Android's shared storage is case-insensitive.
 */
object ProtectedFolders {
    private val folders = listOf("Android/data", "Android/obb")

    /** True when [relativePath] ("Android/data/com.x/f.pdf") is one of these folders or inside one. */
    fun contains(relativePath: String): Boolean {
        val path = relativePath.trim('/')
        return folders.any { path.equals(it, ignoreCase = true) || path.startsWith("$it/", ignoreCase = true) }
    }
}
