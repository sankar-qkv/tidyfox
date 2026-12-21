package app.tidyfox.core.model.photo

/**
 * Decides a file's [Bucket] from its folder (MediaStore RELATIVE_PATH).
 *
 * Rules match whole folder names, case-insensitively, never substrings: a
 * folder called "Camera360" or "MyScreenshots" is not a camera or screenshot
 * folder. Chat apps are checked first, because WhatsApp and Telegram also
 * save into shared folders such as Download/Telegram.
 */
object BucketClassifier {

    /**
     * Bump whenever a rule changes. Files are classified when scanned, so the
     * scanner forces a full rescan when this differs from the last scan's.
     */
    const val RULES_VERSION = 2

    private val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    /** Folders WhatsApp used at the storage root before Android 11. */
    private val WHATSAPP_FOLDERS = setOf("whatsapp", "whatsapp business")

    /**
     * Shared folders where chat apps save or export files into a subfolder
     * named after the app, e.g. "Movies/WhatsApp" or "Download/Telegram".
     */
    private val CHAT_SHARED_ROOTS = setOf("pictures", "movies", "download", "documents", "music")

    private val SCREENSHOT_FOLDERS = setOf("screenshots", "screenshot")
    private val SCREENSHOT_ROOTS = setOf("dcim", "pictures")

    /**
     * Camera folders under DCIM: "Camera", or a DCF-standard name of three
     * digits and five characters such as "100ANDRO" or "100MEDIA".
     */
    private val DCF_FOLDER = Regex("^\\d{3}[a-z0-9_]{5}$")

    private val DOWNLOAD_ROOTS = setOf("download", "downloads")

    fun classify(relativePath: String?): Bucket {
        val folders = relativePath.orEmpty()
            .replace('\\', '/')
            .split('/')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        val first = folders.getOrNull(0)
        val second = folders.getOrNull(1)
        val third = folders.getOrNull(2)
        val inAndroidMedia = first == "android" && second == "media"

        return when {
            inAndroidMedia && third in WHATSAPP_PACKAGES -> Bucket.WHATSAPP
            first in WHATSAPP_FOLDERS -> Bucket.WHATSAPP
            first in CHAT_SHARED_ROOTS && second in WHATSAPP_FOLDERS -> Bucket.WHATSAPP

            inAndroidMedia && third != null && third.startsWith("org.telegram.") -> Bucket.TELEGRAM
            first == "telegram" -> Bucket.TELEGRAM
            first in CHAT_SHARED_ROOTS && second == "telegram" -> Bucket.TELEGRAM

            first in SCREENSHOT_ROOTS && second in SCREENSHOT_FOLDERS -> Bucket.SCREENSHOTS

            first == "dcim" && second != null && (second == "camera" || DCF_FOLDER.matches(second)) ->
                Bucket.CAMERA

            first in DOWNLOAD_ROOTS -> Bucket.DOWNLOADS
            first == "documents" -> Bucket.DOCUMENTS

            else -> Bucket.OTHER
        }
    }
}
