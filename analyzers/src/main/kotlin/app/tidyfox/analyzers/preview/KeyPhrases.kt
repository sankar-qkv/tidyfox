package app.tidyfox.analyzers.preview

import kotlin.math.ln

/**
 * Five key phrases per file by TF-IDF, where document frequency is counted
 * across the whole library: words every file uses ("unit", "university")
 * score low, words that set this file apart score high.
 *
 * Phrases are one to three words inside one line or sentence. They may not
 * start or end with a stop word ("of the"), may hold one in the middle
 * ("laws of motion"), and never contain a bare number.
 *
 * The library is read twice, so memory stays small however large it is:
 * 1. [count] each file and keep its [PhraseCounts.top] phrases.
 * 2. Count each file again and add it to [DocumentFrequency], which only
 *    tracks the phrases kept in step 1.
 * 3. [pick] each file's phrases.
 */
object KeyPhrases {

    /** Phrase (lower case) to how often it occurs, plus how it was first written. */
    class PhraseCounts internal constructor(
        val counts: Map<String, Int>,
        private val surface: Map<String, String>,
        val wordCount: Int,
    ) {
        /** The [limit] phrases most worth scoring: frequent, longer ones first. */
        fun top(limit: Int = CANDIDATES): List<Phrase> = counts.entries
            .filter { it.value >= minCount() }
            .sortedByDescending { it.value * lengthBoost(it.key) }
            .take(limit)
            .map { Phrase(it.key, display(surface.getValue(it.key)), it.value) }

        /** A long file must repeat a phrase for it to count; a one-page note may not. */
        fun minCount(): Int = if (wordCount >= LONG_DOC_WORDS) 2 else 1
    }

    data class Phrase(val key: String, val display: String, val count: Int)

    /** Library-wide document frequency for a fixed set of phrases. */
    class DocumentFrequency(tracked: Collection<String>) {
        private val counts = HashMap<String, Int>(tracked.size * 2).apply { tracked.forEach { put(it, 0) } }
        var documents: Int = 0
            private set

        fun add(file: PhraseCounts) {
            documents++
            for (key in file.counts.keys) counts.computeIfPresent(key) { _, n -> n + 1 }
        }

        fun of(key: String): Int = counts[key] ?: 0
    }

    /**
     * Counts the phrases in [text]. Scans character by character: this runs
     * over every page in the library, where regular expressions are many
     * times slower.
     */
    fun count(text: String): PhraseCounts {
        val counts = HashMap<String, Int>()
        val surface = HashMap<String, String>()
        val run = ArrayList<String>()
        var words = 0
        fun flushRun() {
            addPhrases(run, counts, surface)
            run.clear()
        }
        val end = minOf(text.length, MAX_CHARS)
        var i = 0
        while (i < end) {
            val wordEnd = wordEnd(text, i, end)
            if (wordEnd == i) {
                if (breaksSegment(text, i, end)) flushRun()
                i += Character.charCount(text.codePointAt(i))
                continue
            }
            val word = text.substring(i, wordEnd)
            words++
            if (word.length < 2 || word.none { it.isLetter() }) flushRun() else run += word
            i = wordEnd
        }
        flushRun()
        return PhraseCounts(counts, surface, words)
    }

    /**
     * Where the word starting at [start] ends, or [start] if none does.
     * Words are letters (of any script, with combining marks) and digits,
     * and may hold single apostrophes or hyphens inside.
     */
    private fun wordEnd(text: String, start: Int, end: Int): Int {
        var i = start
        while (i < end) {
            val joined = i > start && text[i] in WORD_JOINERS
            val at = if (joined) i + 1 else i
            if (at >= end) break
            val codePoint = text.codePointAt(at)
            if (!isWordPart(codePoint)) break
            i = at + Character.charCount(codePoint)
        }
        return i
    }

    private fun isWordPart(codePoint: Int): Boolean = when (codePoint) {
        in 'a'.code..'z'.code, in 'A'.code..'Z'.code, in '0'.code..'9'.code -> true
        in 0 until FIRST_NON_ASCII -> false
        else -> (WORD_TYPES shr Character.getType(codePoint)) and 1 == 1
    }

    /** Phrases never cross a line, a sentence, a list mark or a spaced hyphen. */
    private fun breaksSegment(text: String, i: Int, end: Int): Boolean =
        text[i] in SEGMENT_BREAKS ||
            text[i] == '-' && i > 0 && i + 1 < end && text[i - 1].isWhitespace() && text[i + 1].isWhitespace()

    /** Up to [limit] phrases, best first, no word repeated across them. */
    fun pick(candidates: List<Phrase>, df: DocumentFrequency, limit: Int = PICKED): List<String> {
        val n = df.documents
        val scored = candidates.mapNotNull { phrase ->
            val docs = df.of(phrase.key).coerceAtLeast(1)
            // A phrase in most files says nothing about this one.
            if (n >= MIN_LIBRARY && docs * 2 > n) return@mapNotNull null
            val score = (1 + ln(phrase.count.toDouble())) * ln(1.0 + n.toDouble() / docs) * lengthBoost(phrase.key)
            phrase to score
        }.sortedByDescending { it.second }
        val picked = ArrayList<Phrase>()
        for ((phrase, _) in scored) {
            if (picked.size == limit) break
            // No word twice: "functional dependency" then "uses functional" says the same thing again.
            val words = phrase.key.split(' ')
            if (picked.none { other -> other.key.split(' ').any { it in words } }) picked += phrase
        }
        return picked.map { it.display }
    }

    private fun addPhrases(run: List<String>, counts: MutableMap<String, Int>, surface: MutableMap<String, String>) {
        val lower = run.map { it.lowercase() }
        val isStop = lower.map { it in STOP_WORDS }
        for (start in run.indices) {
            if (isStop[start]) continue
            var key = ""
            for (last in start until minOf(start + MAX_WORDS, run.size)) {
                key = if (last == start) lower[start] else key + ' ' + lower[last]
                if (isStop[last] || last == start && key.length < MIN_SINGLE_WORD) continue
                val seen = counts[key] ?: 0
                counts[key] = seen + 1
                if (seen == 0) surface[key] = run.subList(start, last + 1).joinToString(" ")
            }
        }
    }

    private fun lengthBoost(key: String): Double = when (key.count { it == ' ' }) {
        0 -> 1.0
        1 -> 1.4
        else -> 1.6
    }

    /** Lower case, except short all-capital words, which are acronyms (DBMS, SQL, TCP). */
    internal fun display(surface: String): String = surface.split(' ').joinToString(" ") { word ->
        val letters = word.filter { it.isLetter() }
        if (letters.length in 2..MAX_ACRONYM && letters.all { it.isUpperCase() }) word else word.lowercase()
    }

    private const val WORD_JOINERS = "'’-"

    private const val SEGMENT_BREAKS = "\n\r.,;:!?()[]{}\"“”|•·/\\<>=+*#@&%$^~_–—"

    private const val FIRST_NON_ASCII = 128

    /** Letters, combining marks and numbers, as a bit set of [Character.getType] values. */
    private val WORD_TYPES = listOf(
        Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER,
        Character.OTHER_LETTER, Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
        Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
    ).fold(0) { bits, type -> bits or (1 shl type.toInt()) }

    internal val STOP_WORDS = setOf(
        "a", "about", "above", "after", "again", "against", "all", "also", "am", "an", "and", "any", "are", "as", "at",
        "be", "because", "been", "before", "being", "below", "between", "both", "but", "by", "can", "could", "did",
        "do", "does", "doing", "down", "during", "each", "eg", "etc", "few", "for", "from", "further", "had", "has",
        "have", "having", "he", "her", "here", "hers", "him", "his", "how", "however", "i", "ie", "if", "in", "into",
        "is", "it", "its", "itself", "just", "let", "may", "me", "might", "more", "most", "must", "my", "no", "nor",
        "not", "now", "of", "off", "on", "once", "one", "only", "or", "other", "our", "ours", "out", "over", "own",
        "same", "shall", "she", "should", "so", "some", "such", "than", "that", "the", "their", "them", "then",
        "there", "these", "they", "this", "those", "through", "thus", "to", "too", "two", "under", "until", "up",
        "upon", "us", "use", "used", "using", "very", "via", "was", "we", "were", "what", "when", "where", "which",
        "while", "who", "whom", "why", "will", "with", "within", "without", "would", "yet", "you", "your", "yours",
        // Words of the page, not of the subject.
        "fig", "figure", "page", "slide", "example", "examples", "following", "given", "shown", "see",
    )

    private const val MAX_CHARS = 200_000
    private const val MAX_WORDS = 3
    private const val MIN_SINGLE_WORD = 3
    private const val MAX_ACRONYM = 5
    private const val LONG_DOC_WORDS = 300
    private const val MIN_LIBRARY = 10
    const val CANDIDATES = 50
    const val PICKED = 5
}
