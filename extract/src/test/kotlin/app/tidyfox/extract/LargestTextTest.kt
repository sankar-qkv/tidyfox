package app.tidyfox.extract

import app.tidyfox.extract.LargestText.Line
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LargestTextTest {

    private val body = listOf(
        Line("A scheduler picks the next process to run on the CPU.", 11f),
        Line("Round robin gives each process a fixed time slice.", 11f),
    )

    @Test
    fun aPageInOneSizeHasNoTitle() {
        assertThat(LargestText.pick(body + Line("Process Scheduling", 11.5f))).isNull()
    }

    @Test
    fun takesTheFirstRunOfLargestLinesAndNothingAfter() {
        val lines = listOf(Line("Tidyfox Institute of Technology", 11f), Line("Operating", 26f), Line("Systems", 25f)) +
            body + Line("Appendix", 26f)

        assertThat(LargestText.pick(lines)).isEqualTo("Operating Systems")
    }

    @Test
    fun bigNumbersAndInitialsAreNotTitles() {
        val lines = listOf(Line("12", 40f), Line("OS", 40f), Line("Deadlocks", 20f)) + body

        assertThat(LargestText.pick(lines)).isEqualTo("Deadlocks")
    }

    @Test
    fun aRunLongerThanATitleIsNotOne() {
        val poster = (1..3).map { Line("A very long sentence set in large type that keeps going on and on", 20f) }

        assertThat(LargestText.pick(poster + body)).isNull()
    }
}
