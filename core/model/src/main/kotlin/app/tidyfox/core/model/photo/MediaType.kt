package app.tidyfox.core.model.photo

/** What kind of file a [MediaItem] is, derived from its MIME type. */
enum class MediaType {
    IMAGE,
    VIDEO,
    OTHER,
    ;

    companion object {
        /** Maps a MIME type such as "image/jpeg" to a type. Unknown or missing types are [OTHER]. */
        fun fromMimeType(mimeType: String?): MediaType {
            val major = mimeType?.substringBefore('/')?.trim()?.lowercase() ?: return OTHER
            return when (major) {
                "image" -> IMAGE
                "video" -> VIDEO
                else -> OTHER
            }
        }
    }
}
