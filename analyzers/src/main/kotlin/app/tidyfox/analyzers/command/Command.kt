package app.tidyfox.analyzers.command

import java.time.LocalDate
import java.time.YearMonth

enum class CommandAction {
    FIND, ARCHIVE, TRASH, MOVE, RENAME;

    /** Only finding leaves every file as it is. */
    val changesFiles: Boolean get() = this != FIND
}

/** The file types a person names in a command, with the extensions each covers. */
enum class CommandType(vararg extensions: String) {
    PDF("pdf"),
    SLIDES("pptx", "ppt", "odp", "pps", "ppsx"),
    WORD("docx", "doc", "odt", "rtf"),
    TEXT("txt", "md", "markdown"),
    SHEET("xlsx", "xls", "csv", "ods"),
    ZIP("zip", "rar", "7z"),
    IMAGE("jpg", "jpeg", "png", "webp", "heic", "gif"),
    VIDEO("mp4", "mkv", "mov", "3gp", "webm", "avi"),
    AUDIO("mp3", "m4a", "aac", "opus", "ogg", "wav", "flac"),
    APK("apk", "apks", "xapk"),
    ;

    val extensions: Set<String> = extensions.toSet()

    companion object {
        /** What "files" and "notes" mean: "archive everything from May" must not take photos along. */
        val DOCUMENTS = setOf(PDF, SLIDES, WORD, TEXT)
    }
}

/** Where files are now. */
sealed interface CommandPlace {
    data object Downloads : CommandPlace
    data object WhatsApp : CommandPlace
    data object Telegram : CommandPlace

    /** Any folder with this name. */
    data class Folder(val name: String) : CommandPlace
}

/** A part of the user's studies, which only becomes dates once Tidyfox knows when they began. */
sealed interface StudyPeriod {
    data class Semester(val number: Int) : StudyPeriod
    data class Year(val number: Int) : StudyPeriod
    data object ThisSemester : StudyPeriod
    data object LastSemester : StudyPeriod

    /** Half a year per semester, counted from [start]. Null for a semester before the first. */
    fun datesFrom(start: YearMonth, today: LocalDate): DateSpan? {
        val current = Math.floorDiv(start.until(YearMonth.from(today), java.time.temporal.ChronoUnit.MONTHS), MONTHS.toLong()).toInt() + 1
        return when (this) {
            is Semester -> semester(start, number)
            is Year -> DateSpan(start.plusYears(number - 1L).atDay(1), start.plusYears(number.toLong()).atDay(1))
            ThisSemester -> semester(start, current)
            LastSemester -> semester(start, current - 1)
        }
    }

    private fun semester(start: YearMonth, number: Int): DateSpan? {
        if (number < 1) return null
        val first = start.plusMonths((number - 1L) * MONTHS)
        return DateSpan(first.atDay(1), first.plusMonths(MONTHS.toLong()).atDay(1))
    }

    private companion object {
        const val MONTHS = 6
    }
}

/** Days a file was last modified on: [from] is included, [until] is not. Either may be open. */
data class DateSpan(val from: LocalDate? = null, val until: LocalDate? = null) {
    operator fun contains(day: LocalDate): Boolean = (from == null || day >= from) && (until == null || day < until)

    /** Days in both; what one leaves open, the other decides. */
    fun and(other: DateSpan) = DateSpan(listOfNotNull(from, other.from).maxOrNull(), listOfNotNull(until, other.until).minOrNull())
}

/**
 * What the user asked for. It only describes files; which files those are is
 * looked up later, and nothing happens to them before the user confirms.
 */
data class Command(
    val action: CommandAction,
    /** What the files are about, in the user's words. */
    val topic: String? = null,
    /** Empty when no type was named, which means [CommandType.DOCUMENTS]. */
    val types: Set<CommandType> = emptySet(),
    val place: CommandPlace? = null,
    val dates: DateSpan? = null,
    val period: StudyPeriod? = null,
    val minBytes: Long? = null,
    val maxBytes: Long? = null,
    /** Only files another file makes redundant. */
    val copiesOnly: Boolean = false,
    val largestFirst: Boolean = false,
    /** For a move: a folder on main storage, such as "Documents/Physics". */
    val toFolder: String? = null,
    /** For renaming one file, without an extension. */
    val newName: String? = null,
) {
    /** Says which files, rather than all of them. */
    val isNarrowed: Boolean
        get() = topic != null || types.isNotEmpty() || place != null || dates != null || period != null ||
            minBytes != null || maxBytes != null || copiesOnly
}

/** Why a command is not carried out, not even as a suggestion. */
enum class Refusal {
    /** "Don't delete …": reading past the "don't" would do the opposite. */
    NEGATED,

    /** "All except …": a file missed by the exception would be changed. */
    EXCEPTION,
    TWO_ACTIONS,
    TWO_PERIODS,

    /** "Delete everything". */
    TOO_BROAD,

    /** Something Tidyfox does not do, such as copying or sending. */
    UNSUPPORTED,
}

sealed interface CommandReading {
    data class Understood(val command: Command) : CommandReading
    data class Refused(val why: Refusal) : CommandReading
}
