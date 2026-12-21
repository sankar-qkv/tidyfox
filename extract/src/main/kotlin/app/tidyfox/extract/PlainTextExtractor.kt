package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleSource
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * TXT and Markdown. Reads at most [MAX_BYTES]; a form feed starts a new
 * page. UTF-8 (with or without a byte-order mark) and UTF-16 with a mark are
 * read as such; anything that is not valid UTF-8 is read as Windows-1252,
 * the usual encoding of old notes typed on Windows.
 */
internal class PlainTextExtractor : Extractor {

    override fun supports(ext: String) = ext.lowercase() in setOf("txt", "md", "markdown")

    override fun extract(source: DocumentSource): Extracted {
        val bytes = source.open().use { readAtMost(it, MAX_BYTES) }
        val text = decode(bytes)
        val pages = text.split('\u000C')
        val heading = if (source.file?.extension?.lowercase() in setOf("md", "markdown")) markdownTitle(text) else null
        return Extracted(pages = pages, titleCandidates = candidates(heading to TitleSource.HEADING))
    }

    private fun markdownTitle(text: String): String? = text.lineSequence()
        .take(TITLE_SEARCH_LINES)
        .firstOrNull { it.startsWith("# ") }
        ?.removePrefix("# ")

    companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
        private const val TITLE_SEARCH_LINES = 40

        internal fun decode(bytes: ByteArray): String {
            fun has(vararg prefix: Int) = bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
            return when {
                has(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
                has(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                has(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                else -> strictUtf8(bytes) ?: String(bytes, Charset.forName("windows-1252"))
            }
        }

        private fun strictUtf8(bytes: ByteArray): String? = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            // The read may have cut a multi-byte character at MAX_BYTES; retry without the last 3 bytes.
            if (bytes.size == MAX_BYTES) strictUtf8(bytes.copyOf(bytes.size - 3)) else null
        }
    }
}
