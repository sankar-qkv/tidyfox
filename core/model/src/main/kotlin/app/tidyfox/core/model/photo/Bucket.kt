package app.tidyfox.core.model.photo

/**
 * Where a file came from, decided from its folder by [BucketClassifier].
 * The storage overview shows one total per bucket.
 */
enum class Bucket {
    /** Photos and videos taken with the phone's camera (DCIM/Camera and similar). */
    CAMERA,

    /** Screenshots saved by the system (Pictures/Screenshots, DCIM/Screenshots). */
    SCREENSHOTS,

    /** Media received or sent in WhatsApp or WhatsApp Business. */
    WHATSAPP,

    /** Media received or sent in Telegram. */
    TELEGRAM,

    /** Anything in the Download folder that no chat app claims. */
    DOWNLOADS,

    /** Anything in the Documents folder. */
    DOCUMENTS,

    /** Everything else: other apps' folders, edited copies, and so on. */
    OTHER,
}
