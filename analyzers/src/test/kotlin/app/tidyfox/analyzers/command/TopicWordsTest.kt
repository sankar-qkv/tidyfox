package app.tidyfox.analyzers.command

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TopicWordsTest {

    private fun fits(topic: String, text: String) = TopicWords.of(topic)!!.fits(text)

    @Test
    fun everyWordMustBeThere() {
        assertThat(fits("java lab manual", "Lab_Manual-Java.pdf")).isTrue()
        assertThat(fits("java lab manual", "Lab manual.pdf")).isFalse()
        assertThat(fits("unit 3 dbms", "DBMSUnit3.pptx")).isFalse()
        assertThat(fits("unit 3 dbms", "DBMS Unit3.pptx")).isTrue()
    }

    @Test
    fun aShortWordIsNotFoundInsideALongerOne() {
        assertThat(fits("os", "Cos and Sin.pdf")).isFalse()
        assertThat(fits("ai", "Renewable grain.pdf")).isFalse()
    }

    @Test
    fun shortAndLongFormsAreTheSameTopic() {
        assertThat(fits("OS", "Operating Systems unit 2")).isTrue()
        assertThat(fits("operating systems", "os cat 1.pdf")).isTrue()
        assertThat(fits("maths", "Mathematics II")).isTrue()
    }

    @Test
    fun inRunningTextAShortFormCountsOnlyWhenTyped() {
        assertThat(TopicWords.of("human resources")!!.inText).containsExactly(setOf("human", "resource"))
        assertThat(TopicWords.of("HR")!!.inText).containsExactly(setOf("hr"), setOf("human", "resource"))
        assertThat(TopicWords.of("the unit3 notes")!!.inText).containsExactly(setOf("unit3", "note"))
    }

    @Test
    fun aListIsSeveralTopics() {
        assertThat(TopicWords.parts("physics and chemistry").map { it.fits("Chemistry lab") }).containsExactly(false, true)
        assertThat(TopicWords.parts("physics")).isEmpty()
        assertThat(TopicWords.of("?!")).isNull()
    }
}
