package app.tidyfox.analyzers.copies

import app.tidyfox.analyzers.copies.CopyFinder.Copy
import app.tidyfox.analyzers.copies.CopyFinder.CopySet
import app.tidyfox.analyzers.copies.CopyFinder.Match
import app.tidyfox.analyzers.wordsOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.Instant
import kotlin.random.Random

class CopyFinderTest {

    private val texts = HashMap<Long, List<String>>()

    private fun words(seed: Int, count: Int) = Random(seed).let { r -> (1..count).joinToString(" ") { "word${r.nextInt(5_000)}" } }

    private fun doc(id: Long, text: String?, day: Int = id.toInt(), pages: Int = 3, favorite: Boolean = false, hash: String? = null, inApp: Boolean = false): CopyFinder.Doc {
        texts[id] = wordsOf(text.orEmpty())
        val fingerprint = text?.let { TextFingerprint.of(texts.getValue(id)) }
        return CopyFinder.Doc(id, "f$id.pdf", Instant.ofEpochSecond(day * 86_400L), favorite, inApp, pages, hash, fingerprint)
    }

    private fun find(vararg docs: CopyFinder.Doc) = runBlocking { checkNotNull(CopyFinder.find(docs.toList()) { texts.getValue(it) }) }

    @Test
    fun theNewestOfTheSameTextIsKept() {
        val text = words(1, 200)

        val result = find(doc(1, text), doc(2, text.uppercase()), doc(3, words(2, 200)))

        assertThat(result.copies).containsExactly(CopySet(2, listOf(Copy(1, Match.SAME_TEXT, 0))))
        assertThat(result.similar).isEmpty()
    }

    @Test
    fun aFavoriteIsKeptOverANewerCopy() {
        val text = words(1, 200)

        assertThat(find(doc(1, text, favorite = true), doc(2, text)).copies.single().keepId).isEqualTo(1)
    }

    @Test
    fun theUsersOwnCopyIsKeptOverANewerOneInAnAppsFolder() {
        val text = words(1, 200)

        assertThat(find(doc(1, text), doc(2, text, inApp = true)).copies.single().keepId).isEqualTo(1)
        // An older version of its own is not as complete, so the newer file still wins.
        assertThat(find(doc(1, text), doc(2, "$text one more line", inApp = true)).copies.single().keepId).isEqualTo(2)
    }

    @Test
    fun anOlderVersionWhoseTextIsAllInTheNewOneIsACopy() {
        val text = words(1, 400)

        val result = find(doc(1, text), doc(2, "$text one more closing paragraph", pages = 4))

        assertThat(result.copies).containsExactly(CopySet(2, listOf(Copy(1, Match.PART_OF_KEPT, 4))))
    }

    @Test
    fun anOlderVersionWithTextTheNewOneLacksIsOnlySimilar() {
        val text = words(1, 400)

        val result = find(doc(1, "$text one more closing paragraph"), doc(2, text))

        assertThat(result.copies).isEmpty()
        assertThat(result.similar.map { it.toSet() }).containsExactly(setOf(1L, 2L))
    }

    @Test
    fun sheetsThatDifferInANameAreNeverCopies() {
        val template = words(1, 400)

        val result = find(doc(1, "Asha Rao 24ABC1001 $template"), doc(2, "Ravi Iyer 24ABC1002 $template"))

        assertThat(result.copies).isEmpty()
        assertThat(result.similar).hasSize(1)
    }

    @Test
    fun theSameTextWithMorePagesMayHoldPicturesAndIsOnlySimilar() {
        val text = words(1, 200)

        val result = find(doc(1, text, pages = 9), doc(2, text, pages = 3))

        assertThat(result.copies).isEmpty()
        assertThat(result.similar).hasSize(1)
    }

    @Test
    fun filesWithoutTextMatchOnlyByteForByte() {
        val result = find(doc(1, null, hash = "a"), doc(2, null, hash = "a"), doc(3, null, hash = "b"), doc(4, "a few words"), doc(5, "a few words"))

        assertThat(result.copies).containsExactly(CopySet(2, listOf(Copy(1, Match.SAME_FILE, 0))))
        assertThat(result.similar).isEmpty()
    }

    @Test
    fun everyFileIsInAtMostOneCopySet() {
        val text = words(1, 400)

        val sets = find(doc(1, text), doc(2, text), doc(3, "$text and more"), doc(4, "$text and more words")).copies

        val ids = sets.flatMap { set -> set.copies.map { it.id } + set.keepId }
        assertThat(ids).containsNoDuplicates()
        assertThat(sets.single().keepId).isEqualTo(4)
        assertThat(sets.single().copies.map { it.id }).containsExactly(1L, 2L, 3L)
    }

    @Test
    fun stoppingMidwayGivesNothing() {
        val text = words(1, 400)

        val docs = listOf(doc(1, text), doc(2, "$text more"))
        assertThat(runBlocking { CopyFinder.find(docs, { true }) { texts.getValue(it) } }).isNull()
    }
}
