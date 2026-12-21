package app.tidyfox.extract

/**
 * Rejects titles that tools write by default and that say nothing about the
 * document, such as "Microsoft Word - Document1" or "PowerPoint Presentation".
 */
internal object TitleFilter {

    private val junkPrefixes = listOf("microsoft word - ", "microsoft powerpoint - ", "untitled")
    private val junkExact = setOf(
        "powerpoint presentation", "presentation", "document", "slide 1", "title", "click to add title",
    )
    private val junkPattern = Regex("""^(document|presentation|book)\s*\d*$|\.(docx?|pptx?|pdf|txt|odt|rtf)$""", RegexOption.IGNORE_CASE)

    fun accept(raw: String?): String? {
        val title = raw?.replace(Regex("""\s+"""), " ")?.trim() ?: return null
        val lower = title.lowercase()
        return when {
            title.length < MIN_LENGTH || title.none { it.isLetter() } -> null
            junkPrefixes.any { lower.startsWith(it) } -> null
            lower in junkExact -> null
            junkPattern.containsMatchIn(title) -> null
            else -> title.take(MAX_LENGTH)
        }
    }

    private const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 200
}
