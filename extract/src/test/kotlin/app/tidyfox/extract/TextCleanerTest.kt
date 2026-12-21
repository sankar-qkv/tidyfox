package app.tidyfox.extract

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextCleanerTest {

    @Test
    fun dropsHeadersAndPageNumberFootersRepeatedOnMostPages() {
        val bodies = listOf("Intro to keys", "Joins in depth", "Indexes and B-trees", "Transactions")
        val pages = bodies.mapIndexed { i, body -> "Tidyfox Institute of Technology\n$body\n$body, explained\nPage ${i + 1} of 4" }

        val cleaned = TextCleaner.clean(pages)

        assertThat(cleaned).containsExactlyElementsIn(bodies.map { "$it\n$it, explained" }).inOrder()
    }

    @Test
    fun keepsNumberedHeadingsWhoseNumberDoesNotFollowThePage() {
        val pages = listOf(5, 9, 2, 7).map { "Question $it\nAnswer $it\nWorking for $it\nDone with $it" }

        assertThat(TextCleaner.clean(pages).map { it.lines().first() }).containsExactly("Question 5", "Question 9", "Question 2", "Question 7").inOrder()
    }

    @Test
    fun keepsNumberedLinesInTheMiddleOfThePageEvenIfTheyFollowThePage() {
        val words = listOf("alpha", "beta", "gamma", "delta")
        val pages = (1..4).map { n -> val w = words[n - 1]; "Header $n\n$w aim\nExperiment $n\n$w steps\n$w result" }

        val cleaned = TextCleaner.clean(pages)

        (1..4).forEach { n -> assertThat(cleaned[n - 1]).contains("Experiment $n") }
        // The edge line "Header n" does follow the page number, so it goes.
        assertThat(cleaned.first()).doesNotContain("Header")
    }

    @Test
    fun keepsLinesOnTwoPagesOrFewerAndNeverDropsLinesOfShortDocuments() {
        assertThat(TextCleaner.clean(listOf("Same\nA", "Same\nB"))).containsExactly("Same\nA", "Same\nB").inOrder()
        val three = TextCleaner.clean(listOf("Shared\nA", "Shared\nB", "C"))
        assertThat(three[0]).isEqualTo("A")
        assertThat(three[2]).isEqualTo("C")
    }

    @Test
    fun joinsWordsHyphenatedAcrossLinesButNotRealHyphens() {
        val cleaned = TextCleaner.clean(listOf("Functional dependencies de-\nscribe keys.\nWell-\nKnown stays."))

        assertThat(cleaned.single()).isEqualTo("Functional dependencies describe keys.\nWell-\nKnown stays.")
    }

    @Test
    fun normalizesUnicodeToNfcAndPlainSpaces() {
        val decomposed = "cafe\u0301\u00A0menu\r\nsoft\u00ADhyphen\u0007"

        assertThat(TextCleaner.clean(listOf(decomposed)).single()).isEqualTo("café menu\nsofthyphen")
    }

    @Test
    fun symbolFontBulletsBecomeRealBullets() {
        val page = "\uF0B7 Hertz proved it\n  \uF0A7\tSecond point\nmid\uF0E0line"

        assertThat(TextCleaner.clean(listOf(page)).single()).isEqualTo("• Hertz proved it\n• Second point\nmidline")
    }

    @Test
    fun collapsesSpacesAndBlankLines() {
        assertThat(TextCleaner.clean(listOf("  a   b\t c \n\n\n\n d  ")).single()).isEqualTo("a b c\n\nd")
    }

    @Test
    fun keepsThePageCountEvenWhenAPageEndsUpEmpty() {
        val pages = listOf("Header\nx", "Header", "Header\ny")

        assertThat(TextCleaner.clean(pages)).containsExactly("x", "", "y").inOrder()
    }
}
