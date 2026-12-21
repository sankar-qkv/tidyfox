package app.tidyfox.actions

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.attribute.FileTime
import java.security.DigestInputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** One file to put in a zip, under [name], keeping its modified time. */
internal data class ArchiveEntry(val source: File, val name: String, val modified: Instant)

/** What a verified zip must hold for one entry. */
internal data class ExpectedEntry(val name: String, val sizeBytes: Long, val sha256: String)

/** Writes, verifies and reads zips. An interface so tests can hand the executor a zip that fails verification. */
internal interface Archiver {
    /** Writes [entries] into [zip] and returns each source's SHA-256, in order. */
    fun write(zip: File, entries: List<ArchiveEntry>): List<String>

    /** True only when [zip] opens and holds exactly [expected]: same names, sizes and bytes. */
    fun verify(zip: File, expected: List<ExpectedEntry>): Boolean

    /** Copies entry [name] of [zip] to [to] and returns the SHA-256 of what it wrote. */
    fun extract(zip: File, name: String, to: File): String
}

internal class ZipArchiver : Archiver {

    override fun write(zip: File, entries: List<ArchiveEntry>): List<String> {
        val output = FileOutputStream(zip)
        return output.use { file ->
            val zipOut = ZipOutputStream(file.buffered())
            // Notes and PDFs are mostly compressed already; speed matters more than a few percent.
            zipOut.setLevel(Deflater.BEST_SPEED)
            val hashes = entries.map { entry ->
                zipOut.putNextEntry(ZipEntry(entry.name).apply { lastModifiedTime = FileTime.from(entry.modified) })
                val hash = entry.source.inputStream().use { input -> copyHashing(input) { zipOut.write(it.first, 0, it.second) } }
                zipOut.closeEntry()
                hash
            }
            zipOut.finish()
            zipOut.flush()
            // On disk before anything is verified or any original moves.
            file.fd.sync()
            hashes
        }
    }

    override fun verify(zip: File, expected: List<ExpectedEntry>): Boolean = try {
        ZipFile(zip).use { opened ->
            opened.size() == expected.size && expected.all { want ->
                val entry = opened.getEntry(want.name) ?: return@all false
                // Reading also checks each entry's CRC-32; a mismatch throws.
                entry.size == want.sizeBytes && opened.getInputStream(entry).use { copyHashing(it) { } } == want.sha256
            }
        }
    } catch (_: IOException) {
        false
    }

    override fun extract(zip: File, name: String, to: File): String = ZipFile(zip).use { opened ->
        val entry = opened.getEntry(name) ?: throw IOException("No entry $name in the archive")
        FileOutputStream(to).use { out ->
            val hash = opened.getInputStream(entry).use { input -> copyHashing(input) { out.write(it.first, 0, it.second) } }
            out.fd.sync()
            hash
        }
    }
}

/** SHA-256 of a file's bytes, as lower-case hex. */
internal fun sha256Of(file: File): String = file.inputStream().use { copyHashing(it) { } }

private inline fun copyHashing(input: InputStream, sink: (Pair<ByteArray, Int>) -> Unit): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val hashing = DigestInputStream(input, digest)
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = hashing.read(buffer)
        if (read < 0) break
        sink(buffer to read)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
