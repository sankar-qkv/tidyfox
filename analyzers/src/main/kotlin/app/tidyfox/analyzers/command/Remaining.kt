package app.tidyfox.analyzers.command

/** The part of a command nothing has explained yet. What is read is cut out, so no word counts twice. */
internal class Remaining(text: String) {
    var text: String = text
        private set

    /** Cuts out the first match [read] can make sense of, leaving a mark that words on either side do not join across. */
    fun <T : Any> take(pattern: Regex, read: (MatchResult) -> T?): T? {
        for (match in pattern.findAll(text)) {
            val value = read(match) ?: continue
            text = text.replaceRange(match.range, CUT)
            return value
        }
        return null
    }

    fun takes(pattern: Regex): Boolean = take(pattern) { } != null

    fun replace(with: String) {
        text = with
    }

    /** The stretches of text between the cuts. */
    val pieces: List<String> get() = text.split(CUT.trim())

    companion object {
        const val CUT = " \u0000 "
    }
}
