package app.tidyfox.analyzers.command

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CommandReaderTest {

    private val reader = CommandReader(LocalDate.of(2026, 12, 25))

    /** The same short form as commands.tsv, parts in any order. */
    private fun written(input: String): Set<String> = when (val reading = reader.read(input)) {
        null -> setOf("nothing")
        is CommandReading.Refused -> setOf("refused=" + if (reading.why == Refusal.EXCEPTION) "except" else reading.why.name.lowercase())
        is CommandReading.Understood -> with(reading.command) {
            listOfNotNull(
                action.name.lowercase(),
                topic?.let { "topic=$it" },
                types.ifEmpty { null }?.let { "types=" + it.joinToString(",").lowercase() },
                place?.let {
                    "place=" + when (it) {
                        CommandPlace.Downloads -> "download"
                        CommandPlace.WhatsApp -> "whatsapp"
                        CommandPlace.Telegram -> "telegram"
                        is CommandPlace.Folder -> it.name
                    }
                },
                dates?.from?.let { "from=$it" },
                dates?.until?.let { "until=$it" },
                when (val p = period) {
                    is StudyPeriod.Semester -> "sem=${p.number}"
                    is StudyPeriod.Year -> "year=${p.number}"
                    StudyPeriod.ThisSemester -> "sem=this"
                    StudyPeriod.LastSemester -> "sem=last"
                    null -> null
                },
                minBytes?.let { "min=${size(it)}" },
                maxBytes?.let { "max=${size(it)}" },
                "copies".takeIf { copiesOnly },
                "largest".takeIf { largestFirst },
                toFolder?.let { "to=$it" },
                newName?.let { "name=$it" },
            ).toSet()
        }
    }

    private fun size(bytes: Long) = if (bytes % 1_000_000_000 == 0L) "${bytes / 1_000_000_000}GB" else "${bytes / 1_000_000}MB"

    @Test
    fun readsTheTestCommands() {
        val cases = checkNotNull(javaClass.getResource("/commands.tsv")).readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }
        val wrong = cases.filter { (typed, expected) -> written(typed) != expected.split("; ").toSet() }
            .map { (typed, expected) -> "$typed\n    wanted $expected\n    read   ${written(typed).joinToString("; ")}" }

        println("Commands read as wanted: ${cases.size - wrong.size} of ${cases.size}")
        assertWithMessage(wrong.joinToString("\n")).that(wrong).isEmpty()
    }

    @Test
    fun aSemesterIsHalfAYearFromTheStart() {
        val start = YearMonth.of(2024, 7)
        val today = LocalDate.of(2026, 12, 25)

        assertThat(StudyPeriod.Semester(2).datesFrom(start, today)).isEqualTo(DateSpan(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 7, 1)))
        assertThat(StudyPeriod.Year(2).datesFrom(start, today)).isEqualTo(DateSpan(LocalDate.of(2025, 7, 1), LocalDate.of(2026, 7, 1)))
        assertThat(StudyPeriod.ThisSemester.datesFrom(start, today)).isEqualTo(StudyPeriod.Semester(5).datesFrom(start, today))
        assertThat(StudyPeriod.LastSemester.datesFrom(start, today)).isEqualTo(StudyPeriod.Semester(4).datesFrom(start, today))
        assertThat(StudyPeriod.LastSemester.datesFrom(YearMonth.of(2026, 12), today)).isNull()
    }

    @Test
    fun aFolderNeverLeavesMainStorage() {
        assertThat(Folders.read("../../data")).isEqualTo("Documents/data")
        assertThat(Folders.read("/downloads/new")).isEqualTo("Download/new")
        assertThat(Folders.read("a new folder")).isNull()
    }
}
