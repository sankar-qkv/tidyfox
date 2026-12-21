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

    fun count(text: String): PhraseCounts {
        val counts = HashMap<String, Int>()
        val surface = HashMap<String, String>()
        var words = 0
        val clipped = if (text.length > MAX_CHARS) text.substring(0, MAX_CHARS) else text
        for (segment in clipped.split(SEGMENT_BREAK)) {
            val run = ArrayList<String>()
            fun flushRun() {
                addPhrases(run, counts, surface)
                run.clear()
            }
            for (match in WORD.findAll(segment)) {
                val word = match.value
                words++
                if (word.none { it.isLetter() } || word.length < 2) flushRun() else run += word
            }
            flushRun()
        }
        return PhraseCounts(counts, surface, words)
    }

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
        for (start in run.indices) {
            for (size in 1..MAX_WORDS) {
                val end = start + size
                if (end > run.size) break
                val words = run.subList(start, end)
                val lower = words.map { it.lowercase() }
                if (lower.first() in STOP_WORDS || lower.last() in STOP_WORDS) continue
                if (size == 1 && lower[0].length < MIN_SINGLE_WORD) continue
                val key = lower.joinToString(" ")
                counts[key] = (counts[key] ?: 0) + 1
                surface.putIfAbsent(key, words.joinToString(" "))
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

    /** Words, including Indian scripts (letters plus combining marks) and inner apostrophes or hyphens. */
    private val WORD = Regex("""[\p{L}\p{M}\p{N}]+(?:['’\-][\p{L}\p{M}\p{N}]+)*""")

    /** Phrases never cross a line, a sentence or a list mark. */
    private val SEGMENT_BREAK = Regex("""[\n\r.,;:!?()\[\]{}"“”|•·/\\<>=+*#@&%$^~_–—]+|\s-\s""")

    private val STOP_WORDS = setOf(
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
