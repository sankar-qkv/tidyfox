package app.tidyfox.analyzers.command

/**
 * Whether a name or title says a file is about a topic: it must have every
 * word, or every word of the topic's long or short form ("OS" and "Operating
 * Systems"). Strict on purpose, because commands act on what this finds.
 */
class TopicWords private constructor(
    private val forms: List<Set<String>>,
    /**
     * Words that together make a passage about the topic, without a plural s.
     * A short form counts only if it was typed: in running text "hr" is an
     * hour far more often than human resources.
     */
    val inText: List<Set<String>>,
) {

    fun fits(text: String): Boolean {
        val words = words(text).toSet()
        return forms.any(words::containsAll)
    }

    companion object {
        /** Null when [topic] has no word to look for. */
        fun of(topic: String): TopicWords? {
            val words = telling(topic)
            if (words.isEmpty()) return null
            val others = SAME.filter { words in it }.flatMap { it - setOf(words) }
            // Running text is split at spaces and signs only, so "unit3" stays one word there.
            val typed = TOKEN.findAll(topic).map { singular(it.value.lowercase()) }.toList().let { all -> all.filter { it !in JOINING }.ifEmpty { all }.toSet() }
            return TopicWords(listOf(words) + others, (listOf(typed) + others.filter { form -> form.sumOf { it.length } > SHORT_FORM }).distinct())
        }

        /** "Physics and chemistry" as two topics; empty when the topic names only one. */
        fun parts(topic: String): List<TopicWords> =
            topic.split(Regex("""\s*,\s*|\s+(?:and|or|&)\s+""", RegexOption.IGNORE_CASE)).mapNotNull(::of).takeIf { it.size > 1 }.orEmpty()

        private fun telling(text: String): Set<String> = words(text).let { all -> all.filter { it !in JOINING }.ifEmpty { all }.toSet() }

        /** Lower-case words without a plural s; "Unit3" and "camelCase" are two words each. */
        private fun words(text: String): List<String> = WORD.findAll(text.replace(CAMEL, "$1 $2")).map { singular(it.value.lowercase()) }.toList()

        private fun singular(word: String) = if (word.length > 3 && word.endsWith('s') && !word.endsWith("ss")) word.dropLast(1) else word

        private val WORD = Regex("""[\p{L}\p{M}]+|\p{N}+""")
        private val TOKEN = Regex("""[\p{L}\p{M}\p{N}]+""")
        private const val SHORT_FORM = 3
        private val CAMEL = Regex("""(\p{Ll})(\p{Lu})""")
        private val JOINING = setOf("a", "an", "and", "the", "of", "in", "on", "for", "to", "with", "or", "my", "about")

        private val SAME: List<Set<Set<String>>> = listOf(
            listOf("os", "operating system"),
            listOf("dbms", "database management system", "database management"),
            listOf("cn", "computer network"),
            listOf("dsa", "data structure algorithm"),
            listOf("daa", "design analysis algorithm"),
            listOf("ai", "artificial intelligence"),
            listOf("ml", "machine learning"),
            listOf("dl", "deep learning"),
            listOf("nlp", "natural language processing"),
            listOf("cv", "computer vision"),
            listOf("oop", "oops", "object oriented programming"),
            listOf("se", "software engineering"),
            listOf("toc", "theory computation"),
            listOf("coa", "computer organization architecture", "computer organisation architecture"),
            listOf("iot", "internet things"),
            listOf("hr", "human resource"),
            listOf("maths", "math", "mathematics"),
        ).map { forms -> forms.mapTo(LinkedHashSet()) { telling(it) } }
    }
}
