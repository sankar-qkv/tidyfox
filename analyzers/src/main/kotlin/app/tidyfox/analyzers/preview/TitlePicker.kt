package app.tidyfox.analyzers.preview

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource

/**
 * Picks the title a preview card shows. First match wins, in the order of
 * [TitleSource]: the file's title property, the largest text on a PDF's
 * first page, a first slide's title, a "Title" heading, and last the cleaned
 * file name.
 *
 * A candidate that many different files share ("Department of Computer
 * Science", "UNIT - III") is boilerplate, not a title; [boilerplate] finds
 * those across the library and [pick] skips them.
 *
 * That shared text is often the course name, though. When the title alone
 * says nothing about the subject ("Module 3", "Digital Assignment 1",
 * "CAT 2"), [pick] adds it: "Module 3 · Human Resource Management".
 */
object TitlePicker {

    /**
     * Bump whenever the rules here change, so stored titles are picked again
     * from stored candidates, without reading any file again.
     * 1. First version.
     * 2. Unknown-character boxes tidied; "(anonymous)" is not a title.
     * 3. Generic titles get their subject; a title property that is only a
     *    file name ("Experiment-7.R") is skipped.
     * 4. A subject must appear in the document's text; a college name is
     *    never a title.
     * 5. When the file name means nothing ("DOC-20261127-WA0003"), the
     *    shared subject is the title instead.
     * 6. Tool defaults ("Photo Album", "PptxGenJS Presentation") are not titles.
     * 7. Text from the page must read like a title: no code, no piece of a
     *    sentence, no scrap without a real word.
     * 8. A scanner app's name is not a title.
     */
    const val VERSION = 8

    /**
     * [inText] says whether a subject appears in the document's own text.
     * Title properties outlive the slides they were written for, so a
     * reused deck can carry an old talk's name; a subject the text never
     * mentions is not used.
     */
    fun pick(
        candidates: List<TitleCandidate>,
        fileName: String,
        boilerplate: Set<String> = emptySet(),
        inText: (subject: String) -> Boolean = { true },
    ): TitleCandidate {
        val tidied = candidates.sortedBy { it.source.ordinal }.map { it.copy(text = tidy(it.text)) }
        fun subjects() = tidied.asSequence()
            .filter { key(it.text) in boilerplate }
            .mapNotNull { candidate -> subjectOf(candidate.text)?.let { TitleCandidate(it, candidate.source) } }
            .filter { inText(it.text) }

        val own = tidied.firstOrNull { usable(it.text) && !isStray(it) && key(it.text) !in boilerplate }
        if (own == null) {
            val name = cleanFileName(fileName)
            // A shared course name says more than "DOC-20261127-WA0003".
            if (isMeaningless(name)) subjects().firstOrNull()?.let { return it }
            return TitleCandidate(name, TitleSource.FILE_NAME).withSubject(subjects())
        }
        return own.withSubject(subjects())
    }

    private fun TitleCandidate.withSubject(subjects: Sequence<TitleCandidate>): TitleCandidate {
        if (!isGeneric(text)) return this
        val subject = subjects.firstOrNull { key(it.text) !in key(text) } ?: return this
        return copy(text = "$text · ${subject.text}")
    }

    /**
     * True for names with no real word in them: chat-app names
     * ("DOC-20261127-WA0003"), hashes, numbers and dates.
     */
    fun isMeaningless(name: String): Boolean =
        key(name).split(' ').none { it.length >= MIN_WORD && it.all(Char::isLetter) && it !in NAME_NOISE }

    /**
     * True for titles that name a kind of document but not its subject:
     * "Module 3", "DA-3", "6.Module 4 12.8.25", "Experiment 7", "CAT 1 QP".
     * Every word must be such a word, a number or a short label like "4A".
     */
    fun isGeneric(title: String): Boolean {
        val words = key(title).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        var named = false
        for (word in words) {
            when {
                word in GENERIC_WORDS -> named = true
                LABELLED_NUMBER.matches(word) -> named = true
                NUMBERISH.matches(word) -> Unit
                else -> return false
            }
        }
        return named
    }

    /**
     * The subject in a shared header, or null if it is not one: college
     * names, template text and generic titles are not subjects. A leading
     * or trailing course code is dropped: "BECE204L - Microprocessors and
     * Microcontrollers" gives "Microprocessors and Microcontrollers".
     */
    fun subjectOf(text: String): String? {
        val name = text.replace(LEADING_CODE, "").replace(TRAILING_CODE, "").trim(' ', '-', '/', ':', '|', ',', '–', '.')
        val k = key(name)
        val words = k.split(' ').filter { it.isNotEmpty() }
        return when {
            words.size !in 1..MAX_SUBJECT_WORDS -> null
            k.count { it.isLetter() } < MIN_SUBJECT_LETTERS -> null
            NOT_A_SUBJECT.any { it in " $k " } -> null
            !usable(name) || isGeneric(name) -> null
            else -> name
        }
    }

    /**
     * The subjects [pick] could add for these candidates, for the caller to
     * check against the document's text.
     */
    fun possibleSubjects(candidates: List<TitleCandidate>, boilerplate: Set<String>): List<String> =
        candidates.filter { key(tidy(it.text)) in boilerplate }.mapNotNull { subjectOf(tidy(it.text)) }

    /** True if [text] contains [phrase] as whole words, ignoring case and punctuation. */
    fun mentions(text: String, phrase: String): Boolean = " ${key(text)} ".contains(" ${key(phrase)} ")

    private fun usable(text: String): Boolean {
        val k = key(text)
        return k.isNotEmpty() && k !in JUNK && !FILE_NAME_ONLY.matches(text.trim()) && !isInstitution(k)
    }

    /**
     * True for large text on a page that is not a title: a line of code
     * ("> print (atb)"), a bullet, part of a sentence ("other academic
     * purpose.") or a scrap with no real word ("M)Zu, us o"). A title
     * property was typed as a title, so it is not held to this.
     */
    private fun isStray(candidate: TitleCandidate): Boolean {
        if (candidate.source == TitleSource.METADATA) return false
        val text = candidate.text
        val words = key(text).split(' ')
        val startsLow = text.first().isLowerCase()
        return when {
            CODE.containsMatchIn(text) || STRAY_START.containsMatchIn(text) -> true
            startsLow && (text.last() in SENTENCE_END || words.size >= SENTENCE_WORDS) -> true
            words.size >= SENTENCE_WORDS && NEXT_SENTENCE.containsMatchIn(text) -> true
            // Only for Latin letters: a word can be one or two characters long in other scripts.
            text.all { !it.isLetter() || it in LATIN } -> !isGeneric(text) && words.none { w -> w.count(Char::isLetter) >= MIN_TITLE_WORD }
            else -> false
        }
    }

    /** "Vellore Institute of Technology Chennai", "Department of CSE": a header, never a title. */
    private fun isInstitution(k: String): Boolean =
        k.split(' ').size <= MAX_INSTITUTION_WORDS && INSTITUTION.any { it in " $k " }

    /**
     * Some PDF fonts do not say which character a glyph is, so text comes out
     * with U+FFFD, drawn as a box. Between spaces it is almost always a dash
     * ("Module 4 \uFFFD Tutorial"); anywhere else it is dropped.
     */
    fun tidy(text: String): String = text
        .replace(SPACED_UNKNOWN, " – ")
        .replace(UNKNOWN, "")
        .replace(SPACES, " ")
        .trim()

    /**
     * Candidate keys offered by at least [minFiles] files with different
     * content. Copies of one document share a title rightly, so files are
     * told apart by [Labelled.contentKey], not by file.
     */
    fun boilerplate(files: List<Labelled>, minFiles: Int = SHARED_BY): Set<String> {
        val contents = HashMap<String, MutableSet<String>>()
        for (file in files) {
            for (candidate in file.candidates) {
                contents.getOrPut(key(candidate.text)) { HashSet() } += file.contentKey
            }
        }
        return contents.filterValues { it.size >= minFiles }.keys
    }

    /** One file's candidates; [contentKey] is equal for copies of the same document. */
    data class Labelled(val contentKey: String, val candidates: List<TitleCandidate>)

    /** Case, spacing and punctuation do not make two titles different. */
    fun key(text: String): String = text.lowercase().replace(NON_WORD, " ").trim()

    /**
     * "DBMS_unit_3_notes (1).pdf" becomes "DBMS unit 3 notes": no extension,
     * no copy counters, underscores as spaces.
     */
    fun cleanFileName(name: String): String {
        val dot = name.lastIndexOf('.')
        var base = if (dot > 0 && name.length - dot <= MAX_EXT_LENGTH + 1) name.substring(0, dot) else name
        base = base.replace("%20", " ")
            .replace(COPY_SUFFIX, "")
            .replace(COUNTER, "")
            .replace('_', ' ')
            .replace('+', ' ')
            .replace(SPACES, " ")
            .trim(' ', '-', '.')
        return base.ifEmpty { name }
    }

    private const val UNKNOWN = "\uFFFD"
    private val SPACED_UNKNOWN = Regex("""\s+\uFFFD+\s+""")

    /** Keys of titles that say nothing: placeholders, tool defaults, template labels, closing slides and weekdays. */
    private val JUNK = setOf(
        "anonymous", "untitled", "unknown", "photo album", "pptxgenjs presentation", "ace scanner", "camscanner", "adobe scan",
        "title of the report", "course code course title", "expt no page no", "thank you",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    )

    /** A prompt, a block, an assignment or a lone label: "> print (x)", "if (a) {", "x <- 3", "loop2:". */
    private val CODE = Regex("""^>|[{}]|;$|<-|==|^\S+\d:$""")
    private val STRAY_START = Regex("""^([•▪●]|note\s*:)""", RegexOption.IGNORE_CASE)

    /** A full stop after a real word, with more text after it. "Dr. Rao" and "I.M. Student" do not count. */
    private val NEXT_SENTENCE = Regex("""\p{Ll}{3,}[.?!]\s+\p{Lu}""")
    private const val SENTENCE_END = ".?!,;:()"
    private const val SENTENCE_WORDS = 8
    private const val MIN_TITLE_WORD = 4

    /** Basic Latin to Latin Extended-B. */
    private val LATIN = '\u0000'..'\u024F'

    private val NON_WORD = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val SPACES = Regex("""\s+""")

    /** "(1)", "[2]", " 3" counters that downloads and copies add at the end. */
    private val COUNTER = Regex("""\s*[(\[]\d+[)\]]\s*$""")
    private val COPY_SUFFIX = Regex("""\s*-?\s*copy(\s*\(\d+\))?\s*$""", RegexOption.IGNORE_CASE)

    /** A single token with an extension: a file name some tool wrote as the title. */
    private val FILE_NAME_ONLY = Regex("""^[^\s]+\.[A-Za-z][A-Za-z0-9]{0,4}$""")

    /** Words that name a kind of study document, not its subject. */
    private val GENERIC_WORDS = setOf(
        "module", "modules", "mod", "unit", "units", "chapter", "ch", "lecture", "lec", "part", "pt", "section",
        "da", "digital", "assignment", "assignments", "cat", "fat", "quiz", "test", "exam", "mid", "midterm",
        "tutorial", "tut", "sheet", "experiment", "exp", "expt", "lab", "ex", "exercise", "practical",
        "worksheet", "question", "questions", "paper", "qp", "answer", "answers", "key", "solution", "solutions",
        "notes", "note", "ppt", "slides", "slide", "report", "record", "final", "updated", "revised",
        "new", "and", "of", "no", "set", "week", "day", "session", "class", "sem", "semester", "term", "the", "copy",
        "introduction", "intro", "overview", "basics", "reference", "references", "book", "books", "syllabus", "contents",
    )

    /** "da3", "cat1", "ex6", "m4", "4a": a document label with its number. */
    private val LABELLED_NUMBER = Regex("""^(da|cat|fat|ex|exp|lab|tut|qp|mod|lec|ch|m|u)\d{1,3}[a-z]?$""")

    /** Numbers, dates in pieces, roman numerals and single letters: "3", "14", "iv", "a", "4a". */
    private val NUMBERISH = Regex("""^(\d{1,4}[a-z]?|[ivx]{1,5}|[a-z])$""")

    /** Course codes such as BECE204L, BCSE302P or MAT 1011. */
    private val LEADING_CODE = Regex("""^\s*[A-Z]{2,5}\s?\d{3,4}[A-Z]?\b\s*[-/:|,–]*\s*""")
    private val TRAILING_CODE = Regex("""\s*[-/:|,(–]*\s*[A-Z]{2,5}\s?\d{3,4}[A-Z]?\)?\s*$""")

    private val INSTITUTION = listOf(" institute ", " university ", " college ", " school of ", " department ", " faculty ", " campus ")
    private const val MAX_INSTITUTION_WORDS = 7

    /** Shared headers that are not subjects: colleges, admin pages, templates and the tools that wrote them. */
    private val NOT_A_SUBJECT = INSTITUTION + listOf(
        " deemed ", " vtop ", " hall ticket ", " admit card ", " reservation ", " paper title ", " use style ",
        " pptxgenjs ", " powerpoint ", " microsoft ", " presentation ", " click to ", " author ", " register number ",
        " reg no ", " name of the ",
    )

    /** Letters-only parts of machine-made names that are not words. */
    private val NAME_NOISE = setOf("doc", "img", "vid", "aud", "ptt", "pdf", "scan", "scanned", "file", "download", "document", "copy", "new")
    private const val MIN_WORD = 3

    private const val MAX_SUBJECT_WORDS = 10
    private const val MIN_SUBJECT_LETTERS = 4
    private const val MAX_EXT_LENGTH = 5
    private const val SHARED_BY = 3
}
