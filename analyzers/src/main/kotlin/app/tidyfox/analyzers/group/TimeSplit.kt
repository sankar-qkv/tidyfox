package app.tidyfox.analyzers.group

import java.time.Duration
import java.time.Instant

/**
 * Splits one subject where the files' modified dates have a long gap, so
 * two semesters of the same subject become two groups.
 */
internal object TimeSplit {

    /**
     * Parts smaller than [minSize] join the part closest in time. Files for
     * which [together] is true always end up in one part.
     */
    fun <T> split(items: List<T>, minSize: Int, modified: (T) -> Instant, together: (T) -> Boolean = { false }): List<List<T>> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedBy(modified)
        val firstFixed = sorted.indexOfFirst(together)
        val lastFixed = sorted.indexOfLast(together)
        val parts = ArrayList<MutableList<T>>()
        sorted.forEachIndexed { i, item ->
            val gap = i > 0 && Duration.between(modified(sorted[i - 1]), modified(item)) > GAP
            val insideFixed = firstFixed in 0 until i && i <= lastFixed
            if (parts.isEmpty() || gap && !insideFixed) parts += mutableListOf(item) else parts.last() += item
        }
        while (parts.size > 1) {
            val small = parts.indexOfFirst { it.size < minSize }
            if (small < 0) break
            val before = if (small == 0) null else Duration.between(modified(parts[small - 1].last()), modified(parts[small].first()))
            val after = if (small == parts.lastIndex) null else Duration.between(modified(parts[small].last()), modified(parts[small + 1].first()))
            val first = if (after == null || before != null && before <= after) small - 1 else small
            parts[first] += parts.removeAt(first + 1)
        }
        return parts
    }

    /** Longer than a holiday, shorter than the time until a subject comes round again. */
    private val GAP = Duration.ofDays(122)
}
