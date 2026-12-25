package app.tidyfox.analyzers.command

import java.time.LocalDate

/**
 * Reads a typed sentence as a [Command], with fixed rules: the same words
 * always mean the same thing, and what is left after the action, type, place,
 * date and size is what the files are about. Without an action it is a search.
 */
class CommandReader(private val today: LocalDate) {

    private val dateWords = DateWords(today)

    /** Null when nothing was typed. */
    fun read(input: String): CommandReading? {
        val typed = input.replace('’', '\'').replace('“', '"').replace('”', '"').replace(SPACES, " ").trim().trimEnd('.', '!', '?', ' ')
        if (typed.isEmpty()) return null
        val sentence = typed.replace(POLITE, "")
        if (NEGATED.containsMatchIn(sentence)) return CommandReading.Refused(Refusal.NEGATED)
        if (UNSUPPORTED.containsMatchIn(sentence)) return CommandReading.Refused(Refusal.UNSUPPORTED)

        val rest = Remaining(sentence)
        val verb = VERBS.firstOrNull { (pattern, _) -> rest.takes(pattern) }
        var action = verb?.second ?: CommandAction.FIND
        if (TWO_ACTIONS.containsMatchIn(rest.text) && (action.changesFiles || THEM.containsMatchIn(rest.text))) {
            return CommandReading.Refused(Refusal.TWO_ACTIONS)
        }

        // Taken first, because a folder or a new name may contain any word at all.
        var folder: String? = null
        var newName: String? = null
        if (action == CommandAction.MOVE) {
            val target = takeTarget(rest)
            when {
                target == null -> Unit
                TRASH_CAN.matches(target) -> action = CommandAction.TRASH
                ARCHIVE_FOLDER.matches(target) -> action = CommandAction.ARCHIVE
                else -> folder = Folders.read(target)
            }
        } else if (action == CommandAction.RENAME) {
            newName = rest.take(NEW_NAME) { it.groupValues[1].trim(' ', '"') }?.takeUnless { BETTER_NAMES.containsMatchIn(it) }?.replace(EXTENSION, "")
        }
        val named = generateSequence { rest.take(QUOTED) { it.groupValues[1] } ?: rest.take(FILE_NAME) { it.value } }.toList()

        val copiesOnly = rest.takes(COPIES)
        val largestFirst = rest.takes(LARGEST)
        val size = SizeWords.takeFrom(rest)
        val period = PeriodWords.takeFrom(rest)
        if (period.size > 1) return CommandReading.Refused(Refusal.TWO_PERIODS)
        var dates = dateWords.takeFrom(rest)
        val types = TypeWords.takeFrom(rest)
        val place = PlaceWords.takeFrom(rest)
        if (dates == null && (action.changesFiles || topicOf(rest, named)?.let(BARE_YEAR::matches) == true)) dates = dateWords.takeBareYear(rest)

        // Checked now that "not modified since" is out of the way.
        if (action.changesFiles && EXCEPTION.containsMatchIn(rest.text)) return CommandReading.Refused(Refusal.EXCEPTION)

        val command = Command(
            action, topicOf(rest, named), types, place, dates, period.singleOrNull(), size?.first, size?.second,
            copiesOnly, largestFirst, folder, newName,
        )
        // Renaming only ever offers names, one file at a time.
        val tooBroad = action.changesFiles && action != CommandAction.RENAME && !command.isNarrowed
        return if (tooBroad) CommandReading.Refused(Refusal.TOO_BROAD) else CommandReading.Understood(command)
    }

    /** "to Documents/Physics", but not the "to" of "from January to March". */
    private fun takeTarget(rest: Remaining): String? {
        val (pattern, isDate) = TARGET to { match: MatchResult ->
            dateWords.isPoint(match.groupValues[1]) && Regex("""\bfrom\s+\S+\s*$""", RegexOption.IGNORE_CASE).containsMatchIn(rest.text.take(match.range.first))
        }
        return rest.take(pattern) { match -> if (isDate(match)) null else match.groupValues[1].trim(' ', '"') }
            ?: rest.take(INTO) { it.groupValues[1].trim(' ', '"') }
    }

    /** What is left, without the small words at the edges. */
    private fun topicOf(rest: Remaining, named: List<String>): String? {
        val pieces = rest.pieces.map { piece ->
            piece.replace(STUDY_MATERIAL, " ").split(' ', ',', ':', ';').filter { it.isNotBlank() }
                .dropWhile { it.isSmall() }.dropLastWhile { it.isSmall() }.joinToString(" ")
        }
        return (named + pieces).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
    }

    private fun String.isSmall() = lowercase().trim('\'', '-', '&', '!', '?', '.') in SMALL_WORDS

    private companion object {
        val IGNORE = RegexOption.IGNORE_CASE

        fun starts(pattern: String) = Regex("""^(?:$pattern)\b""", IGNORE)

        val SPACES = Regex("""\s+""")
        val POLITE = Regex(
            """^(?:(?:hey|hi|ok|okay|please|kindly|just|now|tidyfox|can you|could you|will you|would you|help me|let's|lets|""" +
                """i want to|i want you to|i would like to|i'd like to|i need to|i need you to)\b[\s,]*)+""",
            IGNORE,
        )
        val NEGATED = Regex("""^(?:i\s+)?(?:don'?t|do\s+not|never|stop)\b""", IGNORE)
        val UNSUPPORTED = starts("""copy|send|share|email|e-mail|mail|upload|print|edit|merge|convert|summari[sz]e|translate|back ?up|restore|undo|(?:make|create|add)\s+(?:me\s+)?(?:an?\s+)?(?:new\s+)?folders?""")
        const val CHANGES = "archive|zip|compress|trash|delete|remove|erase|discard|move|rename"

        /** Longer phrases first; an action counts only at the start, so "how to delete a node" is a search. */
        val VERBS: List<Pair<Regex, CommandAction>> = listOf(
            Regex("""^(?:find|show|list|see)?\s*(?:me\s+)?(?:my\s+|the\s+|all\s+)*files?\s+with\s+(?:bad|unclear|meaningless|random|useless)\s+names?\b""", IGNORE) to CommandAction.RENAME,
            starts("""(?:give|suggest|find|make|set|get|use)\s+(?:me\s+)?(?:better|proper|good|new|clear|real)\s+names?(?:\s+(?:to|for))?""") to CommandAction.RENAME,
            starts("""(?:better|proper|clearer|new)\s+(?:file\s+)?names?\s+(?:to|for)""") to CommandAction.RENAME,
            starts("""(?:fix|improve|correct|clean up|change)\s+(?:the\s+)?(?:bad\s+|file\s+)?names?(?:\s+(?:of|for))?|rename""") to CommandAction.RENAME,
            starts("""get\s+rid\s+of|throw\s+(?:away|out)|clean(?:\s+up|\s+out)?|clear(?:\s+out)?|trash|delete|delte|delet|remove|erase|discard|bin""") to CommandAction.TRASH,
            // "Zip files over 100 MB" names a type; "zip my notes" is an action.
            starts("""archive|archieve|archve|compress|pack|zip(?!\s+files?\b)""") to CommandAction.ARCHIVE,
            starts("""move|put|transfer|shift|organi[sz]e|sort""") to CommandAction.MOVE,
            starts(
                """find(?:\s+me)?|show(?:\s+me)?|search(?:\s+for)?|look(?:ing)?\s+for|list|get(?:\s+me)?|give\s+me|open|display|locate|fetch|see|""" +
                    """what(?:'s|\s+is|\s+are)|where(?:'s|\s+is|\s+are|\s+did\s+i\s+(?:save|put|keep))|which|i\s+(?:need|want)|do\s+i\s+have|is\s+there""",
            ) to CommandAction.FIND,
        )
        val TWO_ACTIONS = Regex("""(?:\band|\bthen|,)\s+(?:then\s+)?(?:$CHANGES)\b""", IGNORE)
        val THEM = Regex("""\b(?:$CHANGES)\s+(?:them|it|those|these)\b""", IGNORE)
        val EXCEPTION = Regex("""\b(?:except|excluding|besides|other\s+than|apart\s+from|but|not|without|unless|keep)\b""", IGNORE)

        /** The last "to": "move files related to physics to Documents". */
        val TARGET = Regex("""\b(?:into|to)\s+((?:(?!\b(?:into|to)\s).)+)$""", IGNORE)
        val INTO = Regex("""\b(?:in|inside|under)\s+((?:(?!\b(?:in|inside|under)\s).)+)$""", IGNORE)
        val TRASH_CAN = Regex("""(?:the\s+|my\s+)?(?:recycle\s+)?(?:trash|bin)(?:\s+can)?""", IGNORE)
        val ARCHIVE_FOLDER = Regex("""(?:the\s+|my\s+|an\s+)?archives?(?:\s+folder)?""", IGNORE)

        val NEW_NAME = Regex("""\b(?:to|as)\s+(.+)$""", IGNORE)
        val BETTER_NAMES = Regex("""\bnames?$""", IGNORE)
        const val EXTENSIONS = "pdf|pptx?|docx?|txt|md|xlsx?|csv|zip|jpe?g|png|mp4"
        val EXTENSION = Regex("""\.(?:$EXTENSIONS)$""", IGNORE)
        val QUOTED = Regex(""""([^"]+)"""")
        val FILE_NAME = Regex("""[^\s"]+\.(?:$EXTENSIONS)\b""", IGNORE)

        val COPIES = Regex("""\b(?:duplicates?|duplicated|copies|repeated)\b(?:\s+files?\b)?(?:\s+of\b)?""", IGNORE)
        val LARGEST = Regex("""\b(?:biggest|largest|heaviest)\b""", IGNORE)
        val BARE_YEAR = Regex("""(?:19|20)\d\d""")
        val STUDY_MATERIAL = Regex("""\bstudy\s+materials?\b""", IGNORE)
        val SMALL_WORDS = setOf(
            "a", "about", "all", "an", "and", "any", "are", "at", "by", "called", "did", "do", "doc", "docs", "document", "documents", "every",
            "everything", "file", "files", "folder", "for", "from", "got", "have", "i", "in", "is", "just", "latest", "me", "modified", "my", "named", "newest",
            "note", "notes", "of", "on", "one", "ones", "only", "or", "please", "regarding", "related", "some", "stuff", "that", "the", "these",
            "thing", "things", "those", "to", "was", "were", "what", "which", "with", "s", "",
        )
    }
}
