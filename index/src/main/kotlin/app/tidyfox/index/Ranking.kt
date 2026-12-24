package app.tidyfox.index

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln

internal object Ranking {

    /**
     * BM25, the usual keyword score: rare words count more, repeats count
     * less each time, and long chunks get no advantage. [matchInfo] is
     * SQLite's "pcnalx" record for one chunk in one full-text column:
     * phrases, columns, rows, average length, this length, then per phrase
     * hits here, hits everywhere, rows with a hit.
     */
    fun bm25(matchInfo: ByteArray): Double {
        val info = ByteBuffer.wrap(matchInfo).order(ByteOrder.nativeOrder()).asIntBuffer()
        val phrases = info[0]
        val rows = info[2].toDouble()
        val averageLength = info[3].coerceAtLeast(1).toDouble()
        val length = info[4]
        var score = 0.0
        for (phrase in 0 until phrases) {
            val hits = info[5 + 3 * phrase]
            if (hits == 0) continue
            val rowsWithHit = info[5 + 3 * phrase + 2]
            val rarity = ln(1 + (rows - rowsWithHit + 0.5) / (rowsWithHit + 0.5))
            score += rarity * hits * (K1 + 1) / (hits + K1 * (1 - B + B * length / averageLength))
        }
        return score
    }

    /**
     * Files whose name or title holds words of the query, best first; rare
     * words count more. [names] maps a file to its name and title.
     */
    fun byName(query: Query, names: Map<Long, String>): List<Long> {
        val words = names.mapValues { (_, name) -> Query.words(name.replace('_', ' ')).toSet() }
        val rarity = query.terms.associateWith { term ->
            val files = words.values.count { name -> name.any(term::matches) }
            ln(1 + (names.size - files + 0.5) / (files + 0.5))
        }
        return words.mapValues { (_, name) -> query.terms.sumOf { term -> if (name.any(term::matches)) rarity.getValue(term) else 0.0 } }
            .filterValues { it > 0 }
            .entries.sortedByDescending { it.value }
            .map { it.key }
    }

    /**
     * Reciprocal rank fusion: a file's place in each list counts, not its
     * score, so lists scored in different ways can be merged fairly.
     */
    fun fuse(vararg rankings: List<Long>): List<Long> {
        val scores = HashMap<Long, Double>()
        for (ranking in rankings) {
            ranking.forEachIndexed { place, file -> scores.merge(file, 1.0 / (FUSION_K + place + 1), Double::plus) }
        }
        return scores.entries.sortedWith(compareByDescending<Map.Entry<Long, Double>> { it.value }.thenBy { it.key }).map { it.key }
    }

    private const val K1 = 1.2
    private const val B = 0.75
    private const val FUSION_K = 60
}
