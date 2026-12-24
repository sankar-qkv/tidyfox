package app.tidyfox.analyzers.group

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Names a group by the three words that set it apart from the other groups
 * (class-based TF-IDF), like "SQL · Normalization · Schema". Every file
 * counts the same, so one long book cannot name the whole group.
 */
internal object SubjectNames {

    fun name(groups: List<List<WordProfile>>, isCommon: (String) -> Boolean): List<String> {
        val weights = groups.map(::averageShare)
        val overall = HashMap<String, Double>()
        weights.forEach { group -> group.forEach { (word, weight) -> overall.merge(word, weight, Double::plus) } }
        val average = overall.values.sum() / maxOf(1, groups.size)
        return groups.mapIndexed { i, files ->
            val filesWith = HashMap<String, Int>()
            files.forEach { file -> file.top.forEach { filesWith.merge(it.word, 1, Int::plus) } }
            val needed = maxOf(minOf(2, files.size).toDouble(), files.size * MIN_FILE_SHARE)
            val ranked = weights[i].entries
                .filter { filesWith.getValue(it.key) >= needed && !isCommon(it.key) }
                .sortedWith(
                    compareByDescending<Map.Entry<String, Double>> { (word, weight) ->
                        weight * ln(1 + average / overall.getValue(word)) * sqrt(filesWith.getValue(word).toDouble() / files.size)
                    }.thenBy { it.key },
                )
            val picked = ArrayList<String>()
            for ((word, _) in ranked) {
                if (picked.size == WORDS) break
                // "normal" after "normalization" adds nothing.
                if (picked.none { it.take(STEM) == word.take(STEM) }) picked += word
            }
            picked.joinToString(" · ") { word -> display(word, files) }
        }
    }

    private fun averageShare(files: List<WordProfile>): Map<String, Double> {
        val shares = HashMap<String, Double>()
        for (file in files) {
            val total = file.top.sumOf { it.count }.toDouble()
            file.top.forEach { shares.merge(it.word, it.count / total / files.size, Double::plus) }
        }
        return shares
    }

    private fun display(word: String, files: List<WordProfile>): String {
        val uses = files.flatMap { it.top }.filter { it.word == word }
        return if (uses.count { it.acronym } * 2 > uses.size) word.uppercase() else word.replaceFirstChar { it.titlecase() }
    }

    private const val WORDS = 3
    private const val STEM = 5
    private const val MIN_FILE_SHARE = 0.3
}
