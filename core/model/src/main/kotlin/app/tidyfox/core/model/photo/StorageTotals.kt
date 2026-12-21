package app.tidyfox.core.model.photo

/** How many files a bucket holds and how much space they take. */
data class BucketTotal(
    val bucket: Bucket,
    val fileCount: Int,
    val totalBytes: Long,
)

/** How many files of one type there are and how much space they take. */
data class TypeTotal(
    val type: MediaType,
    val fileCount: Int,
    val totalBytes: Long,
)
