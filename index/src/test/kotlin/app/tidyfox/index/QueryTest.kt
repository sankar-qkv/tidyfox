package app.tidyfox.index

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QueryTest {

    private fun query(text: String) = checkNotNull(Query.parse(text))

    @Test
    fun dropsCommonWordsUnlessNothingElseIsLeft() {
        assertThat(query("what is the normal form ").fullText).isEqualTo("\"normal\" OR \"form\"")
        assertThat(query("what is ").fullText).isEqualTo("\"what\" OR \"is\"")
    }

    @Test
    fun theWordBeingTypedMatchesAsABeginning() {
        assertThat(query("dead").fullText).isEqualTo("\"dead*\"")
        assertThat(query("dead ").fullText).isEqualTo("\"dead\"")
        assertThat(query("de").fullText).isEqualTo("\"de\"")
    }

    @Test
    fun searchOperatorsAreJustText() {
        assertThat(query("\"a* OR b\" NEAR/2 -c ").fullText).isEqualTo("\"b\" OR \"near\" OR \"2\" OR \"c\"")
        assertThat(Query.parse(" \"*- ")).isNull()
    }

    @Test
    fun wordsInOtherScriptsStayWhole() {
        assertThat(Query.words("കേരളം हिन्दी")).hasSize(2)
    }

    @Test
    fun theSnippetShowsTheDensestMatchAndMarksIt() {
        val text = "deadlock " + "filler ".repeat(60) + "a deadlock needs mutual exclusion " + "filler ".repeat(60)
        val snippet = Snippet.of(text, query("deadlock mutual exclusion "))

        assertThat(snippet.highlights.map { snippet.text.substring(it) }).containsExactly("deadlock", "mutual", "exclusion").inOrder()
        assertThat(snippet.text).startsWith("…")
        assertThat(snippet.text).endsWith("…")
    }

    @Test
    fun aSnippetWithoutMatchesIsTheStart() {
        val snippet = Snippet.of("short\n  text", query("other "))

        assertThat(snippet.text).isEqualTo("short text")
        assertThat(snippet.highlights).isEmpty()
    }
}
