package app.tidyfox.actions

/**
 * The large-batch rule, shared by documents and photos: a batch over
 * 500 files or 5 GB needs a second confirmation. Decimal gigabytes, as
 * Android shows sizes.
 */
object BatchLimits {
    const val FILES = 500
    const val BYTES = 5_000_000_000L

    fun needsSecondConfirmation(fileCount: Int, totalBytes: Long): Boolean = fileCount > FILES || totalBytes > BYTES
}
