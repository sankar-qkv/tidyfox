package app.tidyfox.analyzers

/** Splits [text] into runs of letters, digits and combining marks, of any script, as written. */
fun wordsOf(text: String): List<String> {
    val words = ArrayList<String>(text.length / 6)
    var start = -1
    var i = 0
    while (i < text.length) {
        val codePoint = text.codePointAt(i)
        if (isWordPart(codePoint)) {
            if (start < 0) start = i
        } else if (start >= 0) {
            words += text.substring(start, i)
            start = -1
        }
        i += Character.charCount(codePoint)
    }
    if (start >= 0) words += text.substring(start)
    return words
}

private fun isWordPart(codePoint: Int): Boolean = Character.isLetterOrDigit(codePoint) || when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}
