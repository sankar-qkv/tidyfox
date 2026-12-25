package app.tidyfox.analyzers.command

private val IGNORE = RegexOption.IGNORE_CASE

/** Words for file types. "Notes" and "files" are not here: they name no type. */
internal object TypeWords {
    /** Not the end of a file's name, and not the start of a longer word. */
    private fun word(pattern: String) = Regex("""(?<![\w.\-])\.?(?:$pattern)(?![\w\-])""", IGNORE)

    private val words: List<Pair<Regex, CommandType>> = listOf(
        word("""pdfs?(?:\s+files?)?""") to CommandType.PDF,
        word("""(?:ppts?|pptx|power\s?points?|slide\s?decks?|slides?|presentations?)(?:\s+files?)?""") to CommandType.SLIDES,
        word("""(?:word|docx?)\s+(?:files?|docs?|documents?)|docx""") to CommandType.WORD,
        word("""(?:txt|text|markdown|md)\s+files?|txt""") to CommandType.TEXT,
        word("""(?:excel|spreadsheets?|xlsx?|csv)(?:\s+(?:files?|sheets?))?""") to CommandType.SHEET,
        word("""zips?(?:\s+files?)?|rar(?:\s+files?)?""") to CommandType.ZIP,
        word("""photos|pictures|images|(?:image|photo)\s+files?""") to CommandType.IMAGE,
        word("""videos|video\s+files?""") to CommandType.VIDEO,
        word("""audios|audio\s+files?|voice\s+notes?|songs""") to CommandType.AUDIO,
        word("""apks?(?:\s+files?)?""") to CommandType.APK,
    )

    fun takeFrom(rest: Remaining): Set<CommandType> {
        val found = words.mapNotNullTo(LinkedHashSet()) { (pattern, type) -> type.takeIf { generateSequence { rest.takes(pattern).takeIf { it } }.any() } }
        // A screenshot is an image by type, but the word also says which images.
        if (found.isEmpty() && Regex("""\bscreenshots?\b""", IGNORE).containsMatchIn(rest.text)) found += CommandType.IMAGE
        return found
    }
}

internal object SizeWords {
    private const val MB = 1_000_000L
    private const val SIZE = """(\d+(?:\.\d+)?)\s*(kb|mb|gb)\b"""
    private const val LARGE_BYTES = 50 * MB

    private val between = Regex("""\b(?:between|from)\s+(\d+(?:\.\d+)?)\s*(kb|mb|gb)?\s*(?:and|to|-)\s*$SIZE""", IGNORE)
    private val over = Regex("""(?:\b(?:over|above|more\s+than|bigger\s+than|larger\s+than|greater\s+than|at\s+least|exceeding)|>)\s*$SIZE""", IGNORE)
    private val orMore = Regex("""\b$SIZE\s*(?:\+|or\s+more|and\s+above|plus\b)""", IGNORE)
    private val under = Regex("""(?:\b(?:under|below|less\s+than|smaller\s+than|at\s+most|up\s*to)|<)\s*$SIZE""", IGNORE)

    /** "Large files", but not "large language models". */
    private val large = Regex("""\b(?:big|large|huge|heavy)\s+(?=(?:old\s+|whatsapp\s+)*(?:files?|documents?|docs?|pdfs?|ppts?|pptx|slides?|presentations?|videos|photos|images|zips?|notes)\b)""", IGNORE)

    /** The least and the most bytes; null when no size is given. */
    fun takeFrom(rest: Remaining): Pair<Long?, Long?>? {
        rest.take(between) { bytes(it.groupValues[1], it.groupValues[2].ifEmpty { it.groupValues[4] }) to bytes(it.groupValues[3], it.groupValues[4]) }
            ?.let { return it }
        val least = rest.take(over, ::size) ?: rest.take(orMore, ::size)
        val most = rest.take(under, ::size)
        return if (least != null || most != null) least to most else if (rest.takes(large)) LARGE_BYTES to null else null
    }

    private fun size(match: MatchResult): Long = bytes(match.groupValues[1], match.groupValues[2])

    /** Thousands, as Android shows sizes. */
    private fun bytes(number: String, unit: String): Long =
        (number.toDouble() * when (unit.lowercase()) { "kb" -> 1_000L; "gb" -> 1_000 * MB; else -> MB }).toLong()
}

internal object PeriodWords {
    private val ordinals = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")
    private val ordinal = """(${ordinals.joinToString("|")}|\d(?:st|nd|rd|th))"""
    private const val SEM = """sem(?:e?i?ster)?s?\b"""

    private val nthSemester = Regex("""$FROM$ordinal\s+$SEM(?:'s)?""", IGNORE)
    private val semesterN = Regex("""$FROM\b$SEM\s*(?:no\.?\s*)?(\d)\b(?!\s*(?:and|&|,|to|-)\s*\d)""", IGNORE)
    private val semesters = Regex("""\bsem\w*\s*\d\s*(?:and|&|,|to|-)\s*\d""", IGNORE)
    private val nthYear = Regex("""$FROM$ordinal\s+year\b(?:'s)?""", IGNORE)
    private val yearN = Regex("""$FROM\byear\s+(\d)\b""", IGNORE)
    private val near = Regex("""$FROM\b(last|previous|this|current)\s+$SEM(?:'s)?""", IGNORE)
    private const val FROM = """(?:\b(?:from|in|of|during)\s+)?(?:\b(?:the|my)\s+)?"""

    /** Every period named; more than one is a request Tidyfox does not take. */
    fun takeFrom(rest: Remaining): List<StudyPeriod> = buildList {
        while (true) add(rest.take(semesters) { StudyPeriod.Semester(1) } ?: break).also { add(StudyPeriod.Semester(2)) }
        while (true) add(rest.take(nthSemester) { StudyPeriod.Semester(number(it.groupValues[1])) } ?: break)
        while (true) add(rest.take(semesterN) { it.groupValues[1].toInt().takeIf { n -> n > 0 }?.let(StudyPeriod::Semester) } ?: break)
        while (true) add(rest.take(nthYear) { StudyPeriod.Year(number(it.groupValues[1])) } ?: break)
        while (true) add(rest.take(yearN) { it.groupValues[1].toInt().takeIf { n -> n > 0 }?.let(StudyPeriod::Year) } ?: break)
        while (true) {
            add(
                rest.take(near) { if (it.groupValues[1].lowercase() in setOf("this", "current")) StudyPeriod.ThisSemester else StudyPeriod.LastSemester }
                    ?: break,
            )
        }
    }

    private fun number(word: String): Int = word.first().digitToIntOrNull() ?: (ordinals.indexOf(word.lowercase()) + 1)
}

internal object PlaceWords {
    private const val IN = """(?:\b(?:from|in|on|inside|within|under)\s+)"""
    private const val THE = """(?:(?:the|my)\s+)?"""

    private val places: List<Pair<Regex, CommandPlace>> = listOf(
        Regex("""$IN?$THE\bwhatsapp\b(?:'s)?(?:\s+(?:folder|chats?))?""", IGNORE) to CommandPlace.WhatsApp,
        Regex("""$IN?$THE\btelegram\b(?:\s+(?:folder|chats?))?""", IGNORE) to CommandPlace.Telegram,
        Regex("""$IN$THE\bdownloads?\b(?:\s+folder)?|\bdownloads\b|\b(?:did\s+i\s+|i\s+)?download(?:ed)?\b""", IGNORE) to CommandPlace.Downloads,
    )
    private val folderCalled = Regex("""$IN$THE\bfolder\s+(?:called\s+|named\s+)?([^\u0000]+?)\s*(?=\u0000|$)""", IGNORE)
    private val calledFolder = Regex("""$IN$THE([^\s\u0000]+(?:\s+[^\s\u0000]+)?)\s+folder\b""", IGNORE)

    fun takeFrom(rest: Remaining): CommandPlace? {
        // Every mention goes, so that "downloaded from WhatsApp" leaves no word behind; the first kind wins.
        val known = places.filter { (pattern, _) -> generateSequence { rest.takes(pattern).takeIf { it } }.count() > 0 }.map { it.second }
        return known.firstOrNull()
            ?: (rest.take(folderCalled) { it.groupValues[1] } ?: rest.take(calledFolder) { it.groupValues[1] })?.let { CommandPlace.Folder(it.trim()) }
    }
}

/** Reads where files should go. */
object Folders {
    private val topLevel = listOf("Documents", "Download", "DCIM", "Pictures", "Music", "Movies", "Archive")
    private val called = Regex("""^(?:an?\s+|the\s+|my\s+)?(?:new\s+)?folder\b(?:\s+(?:called|named)\b)?\s*""", IGNORE)
    private val article = Regex("""^(?:an?|the|my)\s+""", IGNORE)
    private val afterwards = Regex("""\s+folder$""", IGNORE)
    private val noName = Regex("""(?:an?|one|the\s+same|a\s+single|a\s+new|another)\s+folder""", IGNORE)
    private val illegal = Regex("""[\\:*?"<>|\u0000]""")
    private const val MAX_NAME = 80

    /** A folder below main storage. One without a known top folder goes into Documents. Null when no name is left. */
    fun read(typed: String): String? {
        if (noName.matches(typed)) return null
        val name = if (called.containsMatchIn(typed)) typed.replace(called, "") else typed.replace(article, "").replace(afterwards, "")
        val parts = name.split('/').map { it.replace(illegal, "").trim().trimStart('.').trim().take(MAX_NAME) }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val top = topLevel.firstOrNull { it.equals(parts.first(), ignoreCase = true) || (it == "Download" && parts.first().equals("downloads", ignoreCase = true)) }
        return (if (top != null) listOf(top) + parts.drop(1) else listOf("Documents") + parts).joinToString("/")
    }
}
