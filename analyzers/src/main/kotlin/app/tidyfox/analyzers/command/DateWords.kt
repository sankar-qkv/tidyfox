package app.tidyfox.analyzers.command

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Finds dates in a command, such as "before March 2025" or "not modified in 2 years". */
internal class DateWords(private val today: LocalDate) {

    /** Takes every date out of [text] and returns the days they allow, or null when there is none. */
    fun takeFrom(text: Remaining): DateSpan? {
        val spans = buildList {
            patterns.forEach { (pattern, read) ->
                while (true) add(text.take(pattern, read) ?: break)
            }
        }
        return spans.reduceOrNull(DateSpan::and)
    }

    /** A year on its own, which may also be part of a name such as "2025 question paper". */
    fun takeBareYear(text: Remaining): DateSpan? = text.take(Regex("""\b($YEAR)\b""", IGNORE)) { point(it.groupValues[1]) }

    fun isPoint(text: String): Boolean = Regex(POINT, IGNORE).matches(text.trim())

    private val patterns: List<Pair<Regex, (MatchResult) -> DateSpan?>> = listOf(
        rule("""$UNTOUCHED\s+since\s+($POINT)""") { DateSpan(until = point(it[1])?.until) },
        rule("""$UNTOUCHED\s+(?:in|for)\s+$MORE($SPAN)""") { DateSpan(until = ago(it[1])) },
        rule("""\bolder\s+than\s+($SPAN)""") { DateSpan(until = ago(it[1])) },
        rule("""\b(?:older\s+than|before)\s+($POINT)""") { DateSpan(until = point(it[1])?.from) },
        rule("""\b(?:over|more\s+than|at\s+least)\s+($SPAN)\s+old\b""") { DateSpan(until = ago(it[1])) },
        rule("""\b(?:from|between)\s+($POINT)\s*(?:to|and|till|until|-|–)\s*($POINT)""") { between(it[1], it[2]) },
        rule("""\b(?:until|till|up\s+to)\s+($POINT)""") { DateSpan(until = point(it[1])?.until) },
        rule("""\bafter\s+($POINT)""") { DateSpan(from = point(it[1])?.until) },
        rule("""\bsince\s+($POINT)""") { DateSpan(from = point(it[1])?.from) },
        rule("""$FROM(?:last|past)\s+($COUNT\s+$UNIT)""") { DateSpan(from = ago(it[1])) },
        rule("""$FROM(last|previous|this)\s+(week|month|year)\b(?:'s)?""") { calendar(it[2], if (it[1].equals("this", true)) 0 else 1) },
        rule("""${FROM}today\b(?:'s)?""") { DateSpan(from = today) },
        rule("""${FROM}yesterday\b(?:'s)?""") { DateSpan(today.minusDays(1), today) },
        rule("""\b(?:from|in|of|during|dated)\s+($POINT)""") { point(it[1]) },
        rule("""\b($MONTH\s+$YEAR)\b""") { point(it[1]) },
        rule("""\brecent(?:ly)?\b""") { DateSpan(from = today.minusDays(RECENT_DAYS)) },
        rule("""\b(?:old|oldest)\b""") { DateSpan(until = today.minusYears(1)) },
    )

    private fun rule(pattern: String, read: (List<String>) -> DateSpan?): Pair<Regex, (MatchResult) -> DateSpan?> =
        Regex(pattern, IGNORE) to { match -> read(match.groupValues) }

    /** "March 2025", "2025", or "March": the last one that has begun. */
    private fun point(text: String, defaultYear: Int? = null): DateSpan? {
        val month = Regex(MONTH, IGNORE).find(text)?.let { MONTHS.indexOf(it.value.take(3).lowercase()) + 1 }
        val year = Regex(YEAR).find(text)?.value?.toInt()
        return when {
            month == null && year == null -> null
            month == null -> DateSpan(LocalDate.of(year!!, 1, 1), LocalDate.of(year + 1, 1, 1))
            else -> {
                val thisYear = YearMonth.of(year ?: defaultYear ?: today.year, month)
                val found = if (year == null && defaultYear == null && thisYear > YearMonth.from(today)) thisYear.minusYears(1) else thisYear
                DateSpan(found.atDay(1), found.plusMonths(1).atDay(1))
            }
        }
    }

    /** In "January to March 2026" both months are in 2026. */
    private fun between(first: String, last: String): DateSpan? {
        val end = point(last) ?: return null
        val start = point(first, defaultYear = end.from?.year) ?: return null
        val from = if (start.from!! > end.from!!) start.from.minusYears(1) else start.from
        return DateSpan(from, end.until)
    }

    private fun calendar(unit: String, back: Long): DateSpan {
        val from = when (unit.lowercase()) {
            "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(back)
            "month" -> today.withDayOfMonth(1).minusMonths(back)
            else -> today.withDayOfYear(1).minusYears(back)
        }
        val until = when (unit.lowercase()) {
            "week" -> from.plusWeeks(1)
            "month" -> from.plusMonths(1)
            else -> from.plusYears(1)
        }
        return DateSpan(from, until.takeIf { back > 0 })
    }

    /** The day "2 years" or "a month" before today. */
    private fun ago(span: String): LocalDate {
        val words = span.lowercase().split(Regex("""\s+"""))
        val count = if (words.size == 1) 1 else words.first().let { it.toLongOrNull() ?: (NUMBERS.indexOf(it) + 1L).coerceAtLeast(1) }
        val unit = words.last()
        return when {
            unit.startsWith("day") -> today.minusDays(count)
            unit.startsWith("week") -> today.minusWeeks(count)
            unit.startsWith("month") -> today.minusMonths(count)
            else -> today.minusYears(count)
        }
    }

    private companion object {
        val IGNORE = RegexOption.IGNORE_CASE
        val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
        val NUMBERS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
        const val RECENT_DAYS = 30L

        const val MONTH = """(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\b"""
        const val YEAR = """(?:19|20)\d\d\b"""
        const val POINT = """(?:$MONTH(?:\s+$YEAR)?|$YEAR)"""
        const val UNIT = """(?:day|week|month|year)s?\b"""
        const val COUNT = """(?:\d{1,3}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"""
        const val SPAN = """(?:(?:$COUNT|an?)\s+)?$UNIT"""
        const val MORE = """(?:(?:the\s+)?(?:last|past)\s+|over\s+|more\s+than\s+|at\s+least\s+)?"""
        const val FROM = """(?:\b(?:from|in|of|during|within)\s+)?(?:\bthe\s+)?\b"""

        /** Android records changes, not reading, so "not opened" can only be answered as "not modified". */
        const val UNTOUCHED = """(?:\b(?:that|which)\s+)?(?:\bi\s+)?\b(?:haven'?t|have\s+not|hasn'?t|has\s+not|not|never|un)\s*(?:been\s+)?(?:modified|changed|edited|touched|updated|opened|used)"""
    }
}
