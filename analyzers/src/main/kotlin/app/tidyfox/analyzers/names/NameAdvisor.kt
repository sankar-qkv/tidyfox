package app.tidyfox.analyzers.names

import app.tidyfox.analyzers.preview.TitlePicker
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.TitleSource

/**
 * Spots file names that say nothing ("DOC-20261127-WA0006.pdf") and offers
 * a better one from the title found inside the file. It only suggests: a
 * file is renamed when the user confirms the new name.
 *
 * It would rather miss a bad name than call a good one bad, so one real
 * word, a course code or a short label such as "DA-3" is enough to leave a
 * name alone.
 */
object NameAdvisor {

    /** The longest suggested name, without its extension. */
    const val MAX_LENGTH = 80

    /** True when nothing in [fileName] tells what the file is. */
    fun isUnclear(fileName: String): Boolean {
        val base = TitlePicker.cleanFileName(fileName)
        if (MACHINE_ID.matches(base) && base.any(Char::isDigit)) return true
        return base.split(SEPARATORS).filter { it.isNotEmpty() }.none(::saysSomething)
    }

    /**
     * "Human Resource Management.pdf" for a file with an unclear name and
     * that title, or null when the name is fine or the title is no better.
     * A title taken from the file name is no help, and a bare "Module 3"
     * would be as hard to place as the old name.
     */
    fun suggest(fileName: String, title: String?, source: TitleSource?): String? {
        if (title == null || source == null || source == TitleSource.FILE_NAME || !isUnclear(fileName)) return null
        // A ticket or form often prints its own number first; the name already was that number.
        val base = asFileName(title.removePrefix(TitlePicker.cleanFileName(fileName))) ?: return null
        if (isUnclear(base) || TitlePicker.isGeneric(base)) return null
        val ext = extensionOf(fileName)
        return if (ext.isEmpty()) base else "$base.$ext"
    }

    /** [text] without the characters storage does not allow in a name, cut at a word; null if nothing is left. */
    fun asFileName(text: String): String? {
        val clean = text.replace(FORBIDDEN, " ").replace(" · ", " - ").replace(SPACES, " ").trim(*EDGES)
        return shorten(clean).trim(*EDGES).ifEmpty { null }
    }

    /** [name], or "name (2).pdf" and so on when [isTaken] says it is in use. */
    fun freeName(name: String, isTaken: (String) -> Boolean): String {
        val ext = extensionOf(name)
        val base = if (ext.isEmpty()) name else name.dropLast(ext.length + 1)
        return generateSequence(1) { it + 1 }
            .map { n -> if (n == 1) name else "$base ($n)" + if (ext.isEmpty()) "" else ".$ext" }
            .first { !isTaken(it) }
    }

    private fun shorten(text: String): String {
        if (fits(text)) return text
        var cut = text
        while (!fits(cut)) cut = cut.dropLast(if (cut.last().isLowSurrogate()) 2 else 1)
        val lastSpace = cut.lastIndexOf(' ')
        return if (text[cut.length] != ' ' && lastSpace >= MAX_LENGTH / 2) cut.take(lastSpace) else cut
    }

    /** Storage counts bytes, and a letter of an Indian script takes three. */
    private fun fits(text: String) = text.length <= MAX_LENGTH && text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES

    private fun saysSomething(token: String): Boolean {
        // Words in other scripts are never machine-made.
        if (token.any { it.isLetter() && it !in LATIN }) return true
        // A word run together with digits, such as "ts5reading".
        if (LETTERS.findAll(token).any { it.value.length >= MIN_INNER_WORD && isWord(it.value) }) return true
        val letters = token.takeWhile(Char::isLetter)
        val rest = token.drop(letters.length)
        return when {
            letters.length < MIN_WORD || !isWord(letters) -> false
            // A word, or "BCSE302L", "unit4", "da3"; not "x8Kj2LmQ9".
            else -> rest.isEmpty() || SHORT_NUMBER.matches(rest)
        }
    }

    /** Six letters or more without a vowel, such as "xkqzvbn", are not a word or a course name. */
    private fun isWord(letters: String): Boolean =
        letters.lowercase() !in NOISE && (letters.length < MIN_VOWEL_CHECK || letters.any { it.lowercaseChar() in VOWELS })

    private const val MIN_WORD = 2
    private const val MIN_INNER_WORD = 5
    private const val MIN_VOWEL_CHECK = 6
    private const val MAX_BYTES = 200
    private const val VOWELS = "aeiouyàáâäãåèéêëìíîïòóôöõùúûü"

    /** Basic Latin to Latin Extended-B. */
    private val LATIN = '\u0000'..'\u024F'

    private val SEPARATORS = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val LETTERS = Regex("""\p{L}+""")
    private val SHORT_NUMBER = Regex("""\d{1,4}\p{L}?""")

    /** A hash or UUID, whole: letters a to f and digits only. Long, because "21ABC0000 DA-1" is made of the same characters. */
    private val MACHINE_ID = Regex("""[0-9a-fA-F][0-9a-fA-F\- ]{18,}[0-9a-fA-F]""")

    private val FORBIDDEN = Regex("""[/\\:*?"<>|\p{Cntrl}]""")
    private val SPACES = Regex("""\s+""")
    private val EDGES = charArrayOf(' ', '.', '-', '–', ',', '_')

    /** Words that chat apps, browsers, cameras and scanner apps put in names, and dates written out. */
    private val NOISE = setOf(
        "wa", "whatsapp", "telegram", "doc", "docs", "document", "documents", "pdf", "docx", "ppt", "pptx", "txt",
        "img", "image", "images", "vid", "video", "aud", "audio", "ptt", "photo", "screenshot",
        "scan", "scans", "scanned", "scanner", "camscanner", "docscanner", "tapscanner", "adobe",
        "file", "files", "download", "downloads", "downloaded", "attachment", "untitled", "unnamed", "noname",
        "new", "copy", "of", "at", "am", "pm", "the", "my", "temp", "tmp", "output", "page", "pages", "no",
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "january", "february", "march", "april", "june", "july", "august", "september", "october", "november", "december",
        "mon", "tue", "wed", "thu", "fri", "sat", "sun",
    )
}
