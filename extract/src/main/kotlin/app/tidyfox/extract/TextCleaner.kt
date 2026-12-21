package app.tidyfox.extract

import java.text.Normalizer

/**
 * Turns raw extracted pages into clean text, page by page (the page count
 * never changes, so page numbers stay right):
 *
 * - Unicode NFC, so the same word typed or extracted two ways matches; this
 *   matters for Indian scripts as much as for accents.
 * - Control characters, soft hyphens and odd spaces removed or made plain.
 * - Symbol-font bullets (Wingdings and the like come out as private-use
 *   characters that no other font can draw) become "•" at a line start and
 *   are dropped elsewhere.
 * - Words split across a line end with a hyphen are joined ("normal-\nization").
 * - Lines repeated on more than half the pages are dropped: headers and
 *   footers such as the college name. A line whose only change is a number
 *   ("Page 3 of 40") is dropped too, but only at the top or bottom of the
 *   page and only when the number rises with the page, so headings such as
 *   "Experiment 2" in the body are kept.
 * - Spaces and blank lines collapsed.
 */
object TextCleaner {

    fun clean(pages: List<String>): List<String> {
        val normalized = pages.map(::normalize)
        val repeated = repeatedLines(normalized)
        val numbered = pageNumberLines(normalized)
        return normalized.map { page ->
            val lines = page.lines()
            val edges = edgeIndices(lines)
            lines.withIndex()
                .filterNot { (i, line) -> line.trim() in repeated || (i in edges && numberedKey(line) in numbered) }
                .joinToString("\n") { it.value.replace(SPACES, " ").trim() }
                .replace(BLANK_LINES, "\n\n")
                .trim()
        }
    }

    internal fun normalize(page: String): String {
        val text = Normalizer.normalize(page, Normalizer.Form.NFC)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\u00AD", "") // soft hyphen
            .replace(ODD_SPACES, " ")
            .replace(CONTROL, "")
        return text
            .replace(PRIVATE_USE_BULLET, "$1• ")
            .replace(PRIVATE_USE, "")
            .replace(HYPHENATED, "$1$2")
    }

    /** Exact lines (trimmed) found on more than half the pages; needs at least three pages to mean anything. */
    private fun repeatedLines(pages: List<String>): Set<String> {
        if (pages.size < MIN_PAGES_FOR_REPEATS) return emptySet()
        val counts = HashMap<String, Int>()
        for (page in pages) {
            page.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet().forEach { counts.merge(it, 1, Int::plus) }
        }
        return counts.filterValues { it * 2 > pages.size }.keys
    }

    /**
     * Keys of top-or-bottom lines that differ only in their numbers, appear
     * on more than half the pages, and carry a number that is the page
     * number plus a fixed offset ("Page 3 of 40", "- 12 -", "CS301 | 7").
     */
    private fun pageNumberLines(pages: List<String>): Set<String> {
        if (pages.size < MIN_PAGES_FOR_REPEATS) return emptySet()
        val seen = HashMap<String, MutableList<Pair<Int, List<Long>>>>()
        pages.forEachIndexed { pageIndex, page ->
            val lines = page.lines()
            edgeIndices(lines).map { lines[it] }.forEach { line ->
                val key = numberedKey(line) ?: return@forEach
                val numbers = DIGITS.findAll(line).mapNotNull { it.value.toLongOrNull() }.toList()
                seen.getOrPut(key) { ArrayList() }.add(pageIndex to numbers)
            }
        }
        return seen.filter { (_, hits) ->
            val onPages = hits.map { it.first }.distinct()
            onPages.size * 2 > pages.size && tracksPageNumber(hits)
        }.keys
    }

    /** True if, at some position, every hit's number minus its page index is the same. */
    private fun tracksPageNumber(hits: List<Pair<Int, List<Long>>>): Boolean {
        val width = hits.minOf { it.second.size }
        return (0 until width).any { k -> hits.map { (page, numbers) -> numbers[k] - page }.distinct().size == 1 }
    }

    /** Indices of the first and last [EDGE_LINES] non-blank lines: where headers and footers sit. */
    private fun edgeIndices(lines: List<String>): Set<Int> {
        val nonBlank = lines.indices.filter { lines[it].isNotBlank() }
        return (nonBlank.take(EDGE_LINES) + nonBlank.takeLast(EDGE_LINES)).toSet()
    }

    /** The line with every number replaced by "#", or null if it has no number. */
    private fun numberedKey(line: String): String? {
        val trimmed = line.trim()
        if (!DIGITS.containsMatchIn(trimmed)) return null
        return trimmed.lowercase().replace(DIGITS, "#").replace(SPACES, " ")
    }

    private const val EDGE_LINES = 2
    private const val MIN_PAGES_FOR_REPEATS = 3
    private val SPACES = Regex("""[ \t]+""")
    private val BLANK_LINES = Regex("""\n{3,}""")
    private val DIGITS = Regex("""\d+""")
    private val ODD_SPACES = Regex("""[\u00A0\u2000-\u200A\u202F\u205F\u3000]""")
    private val CONTROL = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F\uFEFF]""")

    /** A letter, a hyphen at the end of a line, and a lowercase letter on the next. */
    /** Private-use characters (and the spacing after them) opening a line: a symbol-font bullet. */
    private val PRIVATE_USE_BULLET = Regex("""(?m)^([ \t]*)[\uE000-\uF8FF]+[ \t]*""")
    private val PRIVATE_USE = Regex("""[\uE000-\uF8FF]""")

    private val HYPHENATED = Regex("""(\p{L})-[ \t]*\n[ \t]*(\p{Ll})""")
}
