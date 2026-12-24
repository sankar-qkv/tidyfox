package app.tidyfox.index

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RankingTest {

    @Test
    fun rareWordsRepeatsAndShortChunksScoreHigher() {
        fun score(hits: Int, rowsWithHit: Int, length: Int) = Ranking.bm25(matchInfo(1000, 100, length, Triple(hits, 50, rowsWithHit)))

        assertThat(score(1, 5, 100)).isGreaterThan(score(1, 500, 100))
        assertThat(score(3, 5, 100)).isGreaterThan(score(1, 5, 100))
        assertThat(score(1, 5, 50)).isGreaterThan(score(1, 5, 200))
        assertThat(score(0, 5, 100)).isEqualTo(0.0)
    }

    @Test
    fun aFileInTwoListsBeatsTheTopOfOne() {
        assertThat(Ranking.fuse(listOf(1L, 2L), listOf(3L, 2L))).containsExactly(2L, 1L, 3L).inOrder()
    }

    @Test
    fun namesAreMatchedByWordAcrossUnderscores() {
        val names = mapOf(1L to "dbms_unit_2 Normal forms", 2L to "unit test plan", 3L to "timetable")

        assertThat(Ranking.byName(checkNotNull(Query.parse("dbms unit ")), names)).containsExactly(1L, 2L).inOrder()
    }

    @Test
    fun roundingToBytesKeepsTheDirection() {
        val values = FloatArray(Embedding.SIZE) { (it % 7 - 3) * 0.1f }
        val e = Embedding.of(values)

        assertThat(e.vector.sumOf { (it * e.scale).toDouble() * (it * e.scale) }).isWithin(0.01).of(1.0)
        assertThat(Embedding.of(FloatArray(4)).scale).isEqualTo(0f)
    }
}
