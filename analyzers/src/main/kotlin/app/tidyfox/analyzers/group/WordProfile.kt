package app.tidyfox.analyzers.group

import app.tidyfox.analyzers.preview.KeyPhrases

/**
 * What grouping keeps of one file's words: enough to name a subject and to
 * tell real text from misread handwriting, without holding the text itself.
 */
class WordProfile private constructor(
    /** How often each distinct word occurs, by the word's hash. */
    internal val countByHash: Map<Int, Int>,
    /** Words of three letters or more, counting repeats. */
    internal val wordCount: Int,
    /** Everything between spaces, words or not. */
    private val tokenCount: Int,
    /** The most frequent words that carry meaning, most frequent first. */
    internal val top: List<Term>,
) {
    /** [word] is lower case; [acronym] is true when the file mostly writes it in capitals. */
    internal class Term(val word: String, val count: Int, val acronym: Boolean)

    /** The share of the file that looks like words at all; misread handwriting is mostly loose letters and signs. */
    internal val wordShare: Double get() = wordCount.toDouble() / maxOf(1, tokenCount)

    companion object {
        /** [words] as [app.tidyfox.analyzers.wordsOf] splits them, [tokenCount] the number of space-separated pieces. */
        fun of(words: List<String>, tokenCount: Int): WordProfile {
            val counts = HashMap<String, Int>()
            val capitals = HashMap<String, Int>()
            var total = 0
            for (word in words) {
                if (word.length < MIN_LETTERS || word.any { it.isDigit() }) continue
                val key = word.lowercase()
                total++
                counts.merge(key, 1, Int::plus)
                if (word.all { it.isUpperCase() }) capitals.merge(key, 1, Int::plus)
            }
            val top = counts.entries
                .filter { it.key !in KeyPhrases.STOP_WORDS }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(TOP_TERMS)
                .map { (word, n) -> Term(word, n, acronym = word.length <= MAX_ACRONYM && (capitals[word] ?: 0) * 2 > n) }
            val byHash = HashMap<Int, Int>(counts.size * 2)
            counts.forEach { (word, n) -> byHash.merge(word.hashCode(), n, Int::plus) }
            return WordProfile(byHash, total, tokenCount, top)
        }

        private const val MIN_LETTERS = 3
        private const val MAX_ACRONYM = 5
        private const val TOP_TERMS = 60
    }
}
