package app.tidyfox.analyzers.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class KeyPhrasesTest {

    @Test
    fun phrasesStayInsideALineAndSkipStopWordEdges() {
        val counts = KeyPhrases.count("Laws of motion\nthe first law. Newton").counts

        assertThat(counts).containsKey("laws of motion")
        assertThat(counts).containsKey("first law")
        assertThat(counts).doesNotContainKey("of motion")
        assertThat(counts).doesNotContainKey("the first")
        assertThat(counts).doesNotContainKey("motion the")
        assertThat(counts).doesNotContainKey("law newton")
    }

    @Test
    fun numbersBreakPhrasesAndShortWordsAreNotPhrases() {
        val counts = KeyPhrases.count("Intel 8085 microprocessor is an IC").counts

        assertThat(counts).doesNotContainKey("intel 8085")
        assertThat(counts).doesNotContainKey("intel microprocessor")
        assertThat(counts).containsKey("intel")
        assertThat(counts).containsKey("microprocessor")
        assertThat(counts).doesNotContainKey("ic")
    }

    @Test
    fun indianScriptsAreWordsToo() {
        val counts = KeyPhrases.count("भौतिक विज्ञान\nभौतिक विज्ञान").counts

        assertThat(counts["भौतिक विज्ञान"]).isEqualTo(2)
    }

    @Test
    fun wordsInEveryFileLoseToWordsThatSetAFileApart() {
        val files = listOf(
            "University notes\nNormalization removes redundancy. Normalization uses functional dependency.\nfunctional dependency",
            "University notes\nDeadlock needs mutual exclusion. Deadlock avoidance.",
            "University notes\nSorting algorithms. Merge sort.",
        ).map(KeyPhrases::count)
        val df = KeyPhrases.DocumentFrequency(files.flatMap { it.top().map(KeyPhrases.Phrase::key) })
        files.forEach(df::add)

        val picked = KeyPhrases.pick(files[0].top(), df)

        assertThat(picked.first()).isEqualTo("functional dependency")
        assertThat(picked).contains("normalization")
        assertThat(picked.take(3)).containsNoneOf("university notes", "university", "notes")
    }

    @Test
    fun pickedPhrasesDoNotRepeatEachOther() {
        val file = KeyPhrases.count("functional dependency\nfunctional dependency\nfunctional\ndependency theory")
        val df = KeyPhrases.DocumentFrequency(file.top().map(KeyPhrases.Phrase::key))
        df.add(file)

        val picked = KeyPhrases.pick(file.top(), df)

        assertThat(picked).contains("functional dependency")
        assertThat(picked).containsNoneOf("functional", "dependency")
    }

    @Test
    fun acronymsKeepTheirCapitalsAndShoutingDoesNot() {
        assertThat(KeyPhrases.display("DBMS NORMALIZATION")).isEqualTo("DBMS normalization")
        assertThat(KeyPhrases.display("Process Scheduling")).isEqualTo("process scheduling")
    }

    @Test
    fun aLongFileMustRepeatAPhrase() {
        val text = (1..400).joinToString(" ") { "word$it" } + "\nrecursion recursion\nmemoization"
        val top = KeyPhrases.count(text).top(limit = 1000).map { it.key }

        assertThat(top).contains("recursion")
        assertThat(top).doesNotContain("memoization")
    }

    @Test
    fun hyphensAndApostrophesJoinWordsButSpacedHyphensSplitThem() {
        val counts = KeyPhrases.count("Newton's third-order method - Runge kutta-").counts

        assertThat(counts.keys).containsAtLeast("newton's", "third-order", "newton's third-order method", "runge kutta")
        assertThat(counts.keys).doesNotContain("method runge")
    }
}
