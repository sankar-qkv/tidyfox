package app.tidyfox.analyzers.group

import app.tidyfox.analyzers.wordsOf
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class SubjectFinderTest {

    private fun day(date: String): Instant = LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC)

    /** [axis] is the topic; [tilt] makes files of one topic differ a little. */
    private fun doc(id: Long, axis: Int, date: String, text: String, tilt: Float = 0.1f * (id % 5), key: String = "text$id", title: String = "") = SubjectFinder.Doc(
        id = id,
        vector = FloatArray(6) { if (it == axis) 1f else if (it == 5) tilt else 0.02f },
        modified = day(date),
        words = WordProfile.of(wordsOf(text), text.split(' ').size, wordsOf(title)),
        textKey = key,
    )

    private val databases = "SQL normalization schema tables SQL normalization keys"
    private val networks = "routing packets congestion TCP routing packets"

    private fun find(docs: List<SubjectFinder.Doc>, named: Map<Long, Set<Long>> = emptyMap()) = checkNotNull(SubjectFinder.find(docs, named)).subjects

    @Test
    fun filesOnTheSameTopicFormASubjectNamedByItsWords() {
        val docs = (1L..4).map { doc(it, 0, "2024-09-0$it", databases) } + (5L..7).map { doc(it, 1, "2024-09-0$it", networks) } +
            doc(8, 3, "2024-09-08", "lonely cooking recipe rice")

        val subjects = find(docs)

        assertThat(subjects.map { it.memberIds.toSet() }).containsExactly(setOf(1L, 2L, 3L, 4L), setOf(5L, 6L, 7L))
        assertThat(subjects.first { 1L in it.memberIds }.name.split(", ").map { it.lowercase() }).containsExactly("sql", "normalization")
        assertThat(subjects.first { 5L in it.memberIds }.name).contains("outing")
    }

    @Test
    fun aRepeatedPairOfWordsAndTheFilesOwnTitlesNameTheSubject() {
        val text = "renewable energy grid printf waste renewable energy panels printf waste renewable energy printf"
        val energy = (1L..3).map { doc(it, 0, "2024-09-0$it", text, title = "Waste report") }

        val subjects = find(energy + (4L..6).map { doc(it, 1, "2024-09-0$it", networks) })

        assertThat(subjects.first { 1L in it.memberIds }.name.split(", ").map { it.lowercase() }).containsExactly("renewable energy", "waste")
    }

    @Test
    fun twoSemestersOfOneTopicBecomeTwoSubjects() {
        val docs = (1L..3).map { doc(it, 0, "2024-09-0$it", databases) } + (4L..6).map { doc(it, 0, "2025-09-0$it", databases) } +
            (7L..9).map { doc(it, 1, "2024-09-0$it", networks) }

        assertThat(find(docs).map { it.memberIds.toSet() }).containsExactly(setOf(1L, 2L, 3L), setOf(4L, 5L, 6L), setOf(7L, 8L, 9L))
    }

    @Test
    fun copiesCountOnceAndStayTogether() {
        val twoTexts = listOf(1L, 2, 3).map { doc(it, 0, "2024-09-01", databases, key = "same") } + doc(4, 0, "2024-09-02", databases)
        val others = (5L..7).map { doc(it, 1, "2024-09-01", networks) }

        assertThat(find(twoTexts + others).map { it.memberIds.toSet() }).containsExactly(setOf(5L, 6L, 7L))
        val third = doc(8, 0, "2024-09-03", databases)
        assertThat(find(twoTexts + third + others).map { it.memberIds.toSet() }).contains(setOf(1L, 2L, 3L, 4L, 8L))
    }

    @Test
    fun aNamedGroupKeepsItsFilesAndTakesInNewOnes() {
        val docs = (1L..3).map { doc(it, 0, "2024-09-0$it", databases) } + doc(4, 1, "2024-09-04", networks) +
            doc(5, 0, "2024-09-05", databases) + (6L..8).map { doc(it, 2, "2024-09-0$it", "enzymes cells enzymes") }

        val named = find(docs, mapOf(42L to setOf(1L, 2L, 3L, 4L))).single { it.named == 42L }

        assertThat(named.memberIds).containsExactly(1L, 2L, 3L, 4L, 5L)
    }

    @Test
    fun twoNamedGroupsOnOneTopicStayApart() {
        val docs = (1L..4).map { doc(it, 0, "2024-09-0$it", databases) } + (5L..7).map { doc(it, 1, "2024-09-0$it", networks) }

        val subjects = find(docs, mapOf(1L to setOf(1L, 2L), 2L to setOf(3L, 4L)))

        assertThat(subjects.filter { it.named != null }.map { it.memberIds.toSet() }).containsExactly(setOf(1L, 2L), setOf(3L, 4L))
    }

    @Test
    fun garbledScansStayOut() {
        val real = (1L..60).map { doc(it, (it % 3).toInt(), "2024-09-01", if (it % 3 == 0L) databases else networks) }
        val garbled = (61L..64).map { id -> doc(id, 4, "2024-09-01", (1..60).joinToString(" ") { n -> "q${('a' + n % 26)}x${'a' + (id % 26).toInt()}${'a' + n / 26}v" }) }

        assertThat(find(real + garbled).flatMap { it.memberIds }.filter { it > 60 }).isEmpty()
    }

    @Test
    fun emptyAndStoppedRunsAreFine() {
        assertThat(find(emptyList())).isEmpty()
        assertThat(SubjectFinder.find(listOf(doc(1, 0, "2024-09-01", databases))) { true }).isNull()
    }
}
