package app.tidyfox.extract

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChunkerTest {

    @Test
    fun aShortPageIsOneChunkWithItsPageNumber() {
        val chunks = Chunker.chunk(listOf("first page", "", "third page"))

        assertThat(chunks.map { it.page }).containsExactly(1, 3).inOrder()
        assertThat(chunks.map { it.ordinal }).containsExactly(0, 1).inOrder()
        assertThat(chunks[0].text).isEqualTo("first page")
    }

    @Test
    fun aLongPageSplitsBetweenLinesNearTheTarget() {
        val line = List(20) { "word" }.joinToString(" ") // 26 tokens
        val page = List(40) { line }.joinToString("\n")

        val chunks = Chunker.chunk(listOf(page))

        assertThat(chunks.size).isGreaterThan(1)
        chunks.forEach { assertThat(it.tokenCount).isAtMost(Chunker.TARGET_TOKENS) }
        assertThat(chunks.sumOf { it.text.lines().size }).isEqualTo(40)
    }

    @Test
    fun oneHugeLineIsCutIntoPiecesThatFit() {
        val chunks = Chunker.chunk(listOf(List(1000) { "w$it" }.joinToString(" ")))

        chunks.forEach { assertThat(it.tokenCount).isAtMost(Chunker.TARGET_TOKENS) }
        assertThat(chunks.joinToString(" ") { it.text.replace('\n', ' ') }.split(' ')).hasSize(1000)
    }

    @Test
    fun chunksNeverSpanPages() {
        val chunks = Chunker.chunk(listOf("a\nb", "c"))

        assertThat(chunks.map { it.page to it.text }).containsExactly(1 to "a\nb", 2 to "c").inOrder()
    }
}
