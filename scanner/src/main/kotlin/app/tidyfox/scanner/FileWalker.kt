package app.tidyfox.scanner

import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.ProtectedFolders
import app.tidyfox.core.model.file.extensionOf
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.util.concurrent.ForkJoinPool
import java.util.concurrent.RecursiveTask

/**
 * Lists every file on one storage volume, skipping hidden files and folders
 * (names starting with "."; Tidyfox's own trash is one) and the folders in
 * [ProtectedFolders]. Read-only. Symbolic links are not followed.
 *
 * Shared storage sits behind Android's FUSE layer, where each stat is a
 * round trip; one folder at a time leaves most of that time waiting. So
 * folders are listed in parallel, each one a task that forks its subfolders.
 * On a Galaxy M34 with 9,936 files, a rescan right after app start went
 * from 2.8-3.0 s (one folder at a time) to 2.0-2.2 s. Size and time come
 * from one attribute read per entry.
 */
internal class FileWalker(private val parallelism: Int = DEFAULT_PARALLELISM) {

    /** Walks [volumeRoot]; stops early, returning what it has, once [isCancelled] says so. */
    fun walk(volumeRoot: File, isCancelled: () -> Boolean = { false }): List<FileStamp> {
        val root = volumeRoot.toPath()
        val pool = ForkJoinPool(parallelism)
        return try {
            pool.invoke(FolderTask(root, root, shouldStop = isCancelled))
        } finally {
            pool.shutdown()
        }
    }

    private class FolderTask(
        private val root: Path,
        private val dir: Path,
        // Not named isCancelled: ForkJoinTask already has an isCancelled() that would hide it.
        private val shouldStop: () -> Boolean,
    ) : RecursiveTask<List<FileStamp>>() {

        override fun compute(): List<FileStamp> {
            if (shouldStop()) return emptyList()
            val files = ArrayList<FileStamp>()
            val subfolders = ArrayList<FolderTask>()
            val folder = relative(dir)
            try {
                Files.newDirectoryStream(dir).use { entries ->
                    for (entry in entries) {
                        val name = entry.fileName.toString()
                        if (name.startsWith(".")) continue
                        val attrs = try {
                            Files.readAttributes(entry, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                        } catch (_: IOException) {
                            continue // Deleted mid-walk or unreadable: skipped, not fatal.
                        }
                        when {
                            attrs.isDirectory -> if (!ProtectedFolders.contains(relative(entry))) {
                                subfolders += FolderTask(root, entry, shouldStop).also { it.fork() }
                            }
                            attrs.isRegularFile -> files += FileStamp(
                                path = entry.toString(),
                                name = name,
                                ext = extensionOf(name),
                                folder = folder,
                                sizeBytes = attrs.size(),
                                dateModified = wholeSeconds(attrs.lastModifiedTime().toMillis()),
                            )
                        }
                    }
                }
            } catch (_: IOException) {
                // An unreadable folder is skipped, like an unreadable file.
            }
            for (task in subfolders) files += task.join()
            return files
        }

        private fun relative(path: Path) = root.relativize(path).toString().replace(File.separatorChar, '/')
    }

    private companion object {
        const val DEFAULT_PARALLELISM = 4
    }
}

/**
 * Modified times are kept to the second: the folder-picker fallback reports
 * milliseconds on some providers and seconds on others, and labels only ever
 * show months.
 */
internal fun wholeSeconds(epochMillis: Long): Instant = Instant.ofEpochSecond(Math.floorDiv(epochMillis, 1000L))
