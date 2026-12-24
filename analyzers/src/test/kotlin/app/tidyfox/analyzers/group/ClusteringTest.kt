package app.tidyfox.analyzers.group

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

class ClusteringTest {

    /** Always merges the closest pair: slow and obviously right. */
    private fun reference(vectors: List<FloatArray>, cut: Float): Set<Set<Int>> {
        val groups = vectors.indices.map { mutableListOf(it) }.toMutableList()
        while (true) {
            val best = groups.indices.flatMap { a -> (a + 1 until groups.size).map { a to it } }
                .maxByOrNull { (a, b) -> average(vectors, groups[a], groups[b]) } ?: break
            if (average(vectors, groups[best.first], groups[best.second]) < cut) break
            groups[best.first] += groups.removeAt(best.second)
        }
        return groups.map { it.toSet() }.toSet()
    }

    private fun average(vectors: List<FloatArray>, a: List<Int>, b: List<Int>) =
        a.sumOf { i -> b.sumOf { j -> dot(vectors[i], vectors[j]).toDouble() } }.toFloat() / (a.size * b.size)

    @Test
    fun findsTheSameGroupsAsAlwaysMergingTheClosestPair() {
        repeat(5) { seed ->
            val random = Random(seed)
            val centres = List(6) { FloatArray(8) { random.nextFloat() - 0.5f } }
            val vectors = centred(List(48) { i -> FloatArray(8) { centres[i % 6][it] + (random.nextFloat() - 0.5f) * 0.6f } })

            val found = Clustering.cluster(vectors, 0.3f).map { it.members.toSet() }.toSet()

            assertThat(found).isEqualTo(reference(vectors, 0.3f))
        }
    }

    @Test
    fun smallPartsJoinTheCloserNeighbour() {
        val start = Instant.parse("2024-01-01T00:00:00Z")
        val days = listOf(0L, 1, 2, 200, 500, 501, 502)

        val parts = TimeSplit.split(days, 3, { start + Duration.ofDays(it) })

        assertThat(parts).containsExactly(listOf(0L, 1L, 2L, 200L), listOf(500L, 501L, 502L)).inOrder()
    }

    @Test
    fun filesTheUserPutTogetherAreNotSplit() {
        val start = Instant.parse("2024-01-01T00:00:00Z")
        val days = listOf(0L, 1, 2, 300, 301, 302, 700, 701, 702)

        val parts = TimeSplit.split(days, 3, { start + Duration.ofDays(it) }, together = { it == 1L || it == 301L })

        assertThat(parts).containsExactly(listOf(0L, 1L, 2L, 300L, 301L, 302L), listOf(700L, 701L, 702L)).inOrder()
    }
}
