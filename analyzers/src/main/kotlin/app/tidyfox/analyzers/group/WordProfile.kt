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
    /** Two words in a row that the file repeats, such as "finite automata", most frequent first. */
    internal val phrases: List<Term>,
    /** The words of the file's title and name, and each two of them in a row. */
    internal val titled: Set<String>,
) {
    /**
     * [word] is lower case; [acronym] is true when the file mostly writes it in
     * capitals, [isName] when it always starts with a capital, as a person's name does.
     */
    internal class Term(val word: String, val count: Int, val acronym: Boolean, val isName: Boolean)

    /** The share of the file that looks like words at all; misread handwriting is mostly loose letters and signs. */
    internal val wordShare: Double get() = wordCount.toDouble() / maxOf(1, tokenCount)

    companion object {
        /** [words] and [title] as [app.tidyfox.analyzers.wordsOf] splits them, [tokenCount] the number of space-separated pieces. */
        fun of(words: List<String>, tokenCount: Int, title: List<String> = emptyList()): WordProfile {
            val counts = HashMap<String, Int>()
            val capitals = HashMap<String, Int>()
            val small = HashSet<String>()
            var total = 0
            for (word in words) {
                if (word.length < MIN_LETTERS || word.any { it.isDigit() }) continue
                val key = word.lowercase()
                total++
                counts.merge(key, 1, Int::plus)
                if (!word.first().isUpperCase()) small += key
                if (word.all { it.isUpperCase() }) capitals.merge(key, 1, Int::plus)
            }
            val top = counts.entries
                .filter { it.key !in KeyPhrases.STOP_WORDS }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(TOP_TERMS)
                .map { (word, n) -> Term(word, n, acronym = word.length <= MAX_ACRONYM && (capitals[word] ?: 0) * 2 > n, isName = word !in small) }
            val byHash = HashMap<Int, Int>(counts.size * 2)
            counts.forEach { (word, n) -> byHash.merge(word.hashCode(), n, Int::plus) }
            val inTitle = title.map { it.lowercase() }
            return WordProfile(byHash, total, tokenCount, top, phrases(words), (inTitle + inTitle.zipWithNext { a, b -> "$a $b" }).toSet())
        }

        private fun phrases(words: List<String>): List<Term> {
            val counts = HashMap<String, Int>()
            val small = HashSet<String>()
            var previous: String? = null
            // The start of a book says what it is about; all of it would only cost memory.
            for (i in 0 until minOf(words.size, PHRASE_WORDS)) {
                val word = words[i].lowercase()
                val carriesMeaning = word.length >= MIN_LETTERS && word.none { it.isDigit() } && word !in KeyPhrases.STOP_WORDS
                if (carriesMeaning && previous != null && previous != word) {
                    val phrase = "$previous $word"
                    counts.merge(phrase, 1, Int::plus)
                    if (!words[i].first().isUpperCase()) small += phrase
                }
                previous = word.takeIf { carriesMeaning }
            }
            return counts.entries.filter { it.value >= MIN_PHRASE_COUNT }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(TOP_TERMS)
                .map { (phrase, n) -> Term(phrase, n, acronym = false, isName = phrase !in small) }
        }

        private const val MIN_LETTERS = 3
        private const val PHRASE_WORDS = 50_000

        /** Once or twice is chance, or a person's name in a list. */
        private const val MIN_PHRASE_COUNT = 3
        private const val MAX_ACRONYM = 5
        private const val TOP_TERMS = 60
    }
}
