package app.tidyfox.extract

import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource

/**
 * Rejects titles that tools write by default and that say nothing about the
 * document, such as "Microsoft Word - Document1" or "PowerPoint Presentation",
 * and strings that are not titles at all: paths, links, "Page 1", numbers.
 */
internal object TitleFilter {

    private val junkPrefixes = listOf("microsoft word - ", "microsoft powerpoint - ", "untitled")
    private val junkExact = setOf(
        "powerpoint presentation", "presentation", "document", "slide 1", "title", "click to add title",
    )
    private val junkPattern = Regex("""^(document|presentation|book)\s*\d*$|\.(docx?|pptx?|pdf|txt|odt|rtf)$""", RegexOption.IGNORE_CASE)

    /** A path or a link: "C:\Users\...", "/storage/...", "www.x.com". */
    private val pathLike = Regex("""^[a-z]:\\|^/|\\|https?://|www\.""", RegexOption.IGNORE_CASE)

    /** "Page 1", "Slide 3 of 20". */
    private val pageLabel = Regex("""^(page|slide)\s*\d+(\s*of\s*\d+)?$""", RegexOption.IGNORE_CASE)

    fun accept(raw: String?): String? {
        val title = raw?.replace(Regex("""\s+"""), " ")?.trim() ?: return null
        val lower = title.lowercase()
        return when {
            title.length < MIN_LENGTH || title.none { it.isLetter() } -> null
            junkPrefixes.any { lower.startsWith(it) } -> null
            lower in junkExact -> null
            junkPattern.containsMatchIn(title) -> null
            pathLike.containsMatchIn(title) -> null
            pageLabel.matches(title) -> null
            // Mostly digits and symbols ("2023-24 / 3 (A)") is a label, not a title.
            title.count { it.isLetter() } * 2 < title.count { !it.isWhitespace() } -> null
            else -> title.take(MAX_LENGTH)
        }
    }

    private const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 200
}

/** Filtered, de-duplicated candidates in the given order; nulls and junk are dropped. */
internal fun candidates(vararg raw: Pair<String?, TitleSource>): List<TitleCandidate> =
    raw.mapNotNull { (text, source) -> TitleFilter.accept(text)?.let { TitleCandidate(it, source) } }
        .distinctBy { it.text.lowercase() }
