package app.tidyfox.extract

import app.tidyfox.core.model.text.TextChunk
import kotlin.math.ceil

/**
 * Splits cleaned pages into chunks of about [TARGET_TOKENS] tokens. A chunk
 * never spans two pages, so a search hit can open the file at its page, and
 * it breaks between lines where it can: a PDF line, a slide bullet or a
 * paragraph stays whole unless it alone is too long.
 *
 * Tokens are estimated from words (about 1.3 tokens a word for English
 * notes); search will replace the estimate with the embedder's own tokenizer.
 */
object Chunker {

    const val TARGET_TOKENS = 300

    fun chunk(pages: List<String>): List<TextChunk> {
        val chunks = ArrayList<TextChunk>()
        pages.forEachIndexed { index, page ->
            val current = StringBuilder()
            var tokens = 0
            fun emit() {
                if (current.isNotBlank()) chunks += TextChunk(index + 1, chunks.size, current.toString().trim(), tokens)
                current.setLength(0)
                tokens = 0
            }
            for (unit in units(page)) {
                val unitTokens = estimateTokens(unit)
                if (tokens > 0 && tokens + unitTokens > TARGET_TOKENS) emit()
                if (current.isNotEmpty()) current.append('\n')
                current.append(unit)
                tokens += unitTokens
            }
            emit()
        }
        return chunks
    }

    /** The page's non-blank lines, with any line longer than the target cut into word runs that fit. */
    private fun units(page: String): Sequence<String> = page.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .flatMap { line ->
            if (estimateTokens(line) <= TARGET_TOKENS) {
                sequenceOf(line)
            } else {
                line.split(WHITESPACE).chunked(WORDS_PER_PIECE).map { it.joinToString(" ") }.asSequence()
            }
        }

    fun estimateTokens(text: String): Int {
        val words = text.split(WHITESPACE).count { it.isNotEmpty() }
        return ceil(words * TOKENS_PER_WORD).toInt()
    }

    private const val TOKENS_PER_WORD = 1.3
    private val WORDS_PER_PIECE = (TARGET_TOKENS / TOKENS_PER_WORD).toInt()
    private val WHITESPACE = Regex("""\s+""")
}
