package app.tidyfox.extract

import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.model.file.FileItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

/**
 * Finds files that are the same byte for byte. Only files that share their
 * exact size with another are read; no two others can be the same.
 */
class ContentHasher internal constructor(
    private val groups: GroupIndex,
    private val sourceOf: (FileItem) -> DocumentSource,
    private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun hashSizeTwins(shouldStop: () -> Boolean = { false }) = withContext(ioDispatcher) {
        for (file in groups.unhashedSizeTwins()) {
            val hash = try {
                sha256(file, shouldStop)
            } catch (_: IOException) {
                // Gone or unreadable; the next scan notices.
                continue
            } catch (_: SecurityException) {
                continue
            }
            groups.saveContentHash(file, hash ?: return@withContext)
        }
    }

    /** Null if [shouldStop] says so midway. */
    private fun sha256(file: FileItem, shouldStop: () -> Boolean): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        sourceOf(file).open().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                if (shouldStop()) return null
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val BUFFER = 256 * 1024
    }
}
