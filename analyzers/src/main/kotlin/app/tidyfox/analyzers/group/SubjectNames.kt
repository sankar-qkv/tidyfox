package app.tidyfox.analyzers.group

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Names a group by what sets it apart from the other groups (class-based
 * TF-IDF): two words or pairs of words, like "Renewable energy, waste".
 * What the files are called counts for more than what they merely mention,
 * unless it is never written small: a person's name says little about a subject.
 * Every file counts the same, so one long book cannot name the whole group.
 */
internal object SubjectNames {

    fun name(groups: List<List<WordProfile>>, isCommon: (String) -> Boolean): List<String> {
        val weights = groups.map(::averageShare)
        val overall = HashMap<String, Double>()
        weights.forEach { group -> group.forEach { (term, weight) -> overall.merge(term, weight, Double::plus) } }
        val groupsTitled = HashMap<String, Int>()
        groups.forEach { files -> files.flatMapTo(HashSet()) { it.titled }.forEach { groupsTitled.merge(it, 1, Int::plus) } }
        // The owner's name, or "report", heads files on many subjects and describes none.
        val widelyTitled = maxOf(MIN_WIDE, groups.size * WIDE_SHARE)

        return groups.mapIndexed { i, files ->
            val filesWith = HashMap<String, Int>()
            files.forEach { file -> file.terms().forEach { filesWith.merge(it.word, 1, Int::plus) } }
            // An acronym is always in capitals too, but it does describe the files.
            val written = files.flatMap { it.terms() }.filter { !it.isName || it.acronym }.mapTo(HashSet()) { it.word }

            fun score(term: String, weight: Double): Double {
                val words = term.split(' ')
                val isPhrase = words.size > 1
                val share = filesWith.getValue(term).toDouble() / files.size
                val boosted = term in written
                val titled = if (boosted) files.count { term in it.titled }.toDouble() / files.size else 0.0
                val needed = if (isPhrase && titled > 0) MIN_PHRASE_SHARE else MIN_FILE_SHARE
                return when {
                    filesWith.getValue(term) < minOf(2, files.size) || share < needed || words.any { it in FILLERS } -> 0.0
                    !isPhrase && (isCommon(term) || (groupsTitled[term] ?: 0) >= widelyTitled) -> 0.0
                    else -> weight * ln(1 + AVERAGE / overall.getValue(term)) * sqrt(share) * (1 + TITLE_BOOST * titled) * if (isPhrase && boosted) PHRASE_BOOST else 1.0
                }
            }

            val ranked = weights[i].map { (term, weight) -> term to score(term, weight) }.filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first })
            val picked = ArrayList<String>()
            for ((term, _) in ranked) {
                if (picked.size == TERMS) break
                if (picked.none { overlaps(it, term) }) picked += term
            }
            picked.joinToString(", ") { display(it, files) }.replaceFirstChar { it.titlecase() }
        }
    }

    private fun WordProfile.terms() = top + phrases

    private fun averageShare(files: List<WordProfile>): Map<String, Double> {
        val shares = HashMap<String, Double>()
        for (file in files) {
            val total = file.top.sumOf { it.count }.toDouble()
            file.terms().forEach { shares.merge(it.word, it.count / total / files.size, Double::plus) }
        }
        return shares
    }

    /** "normal" after "normalization", or "waves" after "wave", adds nothing. */
    private fun overlaps(a: String, b: String) = a.split(' ').any { x -> b.split(' ').any { y -> sameStem(x, y) } }

    private fun sameStem(a: String, b: String) =
        a.take(STEM) == b.take(STEM) || (minOf(a.length, b.length) >= STEM - 1 && (a.startsWith(b) || b.startsWith(a)))

    private fun display(term: String, files: List<WordProfile>): String = term.split(' ').joinToString(" ") { word ->
        val uses = files.flatMap { it.top }.filter { it.word == word }
        if (uses.count { it.acronym } * 2 > uses.size) word.uppercase() else word
    }

    /** Words of teaching, forms and program code that say nothing about a subject. */
    private val FILLERS = (
        "answer answers question questions explain explanation solution solutions module unit chapter lecture tutorial exercise " +
            "assignment summary note notes name names number numbers type types true false good able taken nil txt pdf com www http " +
            "https org reg edit click hours case cases text title untitled document total date yes find based different various " +
            "consider value values output input sample way ways point points sum mod sheet part hence marked graded correct group " +
            "called need level element elements int char float printf scanf void return include stdio const public private static " +
            "string null elif endif def div span href class main namespace std cout cin endl export default import println addr str incharge"
        ).split(' ').toSet()

    private const val TERMS = 2
    private const val STEM = 5
    private const val AVERAGE = 0.5
    private const val MIN_FILE_SHARE = 0.34
    private const val MIN_PHRASE_SHARE = 0.2
    private const val TITLE_BOOST = 8
    private const val PHRASE_BOOST = 2.5
    private const val MIN_WIDE = 6.0
    private const val WIDE_SHARE = 0.1
}
