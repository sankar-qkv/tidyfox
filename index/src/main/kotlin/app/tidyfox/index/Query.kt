package app.tidyfox.index

/**
 * The words of a search. Common words are dropped unless nothing else is
 * left, and the word still being typed matches as a beginning.
 */
internal class Query private constructor(val text: String, val terms: List<Term>) {

    data class Term(val word: String, val isPrefix: Boolean) {
        fun matches(other: String) = if (isPrefix) other.startsWith(word) else other == word
    }

    /** For SQLite full-text search: any of the words may match; ranking favours chunks with more of them. */
    val fullText: String get() = terms.joinToString(" OR ") { "\"${it.word}${if (it.isPrefix) "*" else ""}\"" }

    /** Where the words occur in [text], in order and without overlaps. */
    fun findIn(text: String): List<IntRange> =
        WORD.findAll(text).filter { m -> terms.any { it.matches(m.value.lowercase()) } }.map { it.range }.toList()

    companion object {
        /** Null when there is nothing to search for. */
        fun parse(input: String): Query? {
            val text = input.trim()
            val words = words(text)
            if (words.isEmpty()) return null
            val typing = input.last().isLetterOrDigit() && words.last().length >= MIN_PREFIX
            val terms = words.mapIndexed { i, word -> Term(word, isPrefix = typing && i == words.lastIndex) }
            val telling = terms.filter { it.word !in COMMON }.ifEmpty { terms }
            return Query(text, telling.distinctBy { it.word }.take(MAX_TERMS))
        }

        fun words(text: String): List<String> = WORD.findAll(text).map { it.value.lowercase() }.toList()

        /** Letters (with the combining marks Indian scripts need) and digits: how SQLite splits the text too. */
        private val WORD = Regex("""[\p{L}\p{M}\p{N}]+""")

        private const val MIN_PREFIX = 3
        private const val MAX_TERMS = 16

        private val COMMON = setOf(
            "a", "an", "and", "are", "as", "at", "be", "by", "can", "do", "does", "for", "from", "how", "i", "if", "in", "is",
            "it", "my", "of", "on", "or", "so", "that", "the", "this", "to", "was", "what", "when", "where", "which", "why", "with",
        )
    }
}

/** Where the words of the search [query] occur in [text], for highlighting. */
fun wordsFound(query: String, text: String): List<IntRange> = Query.parse(query)?.findIn(text).orEmpty()
