package app.tidyfox.analyzers.copies

import java.time.Instant

/**
 * Finds files that are copies of each other, in two strengths:
 * - [CopySet]: every other file adds nothing to the one worth keeping, so
 *   removing them loses no text.
 * - Similar files: nearly the same text, but each says something the other
 *   does not. Two people's lab sheets or two train tickets differ only in a
 *   name or a date, so these are shown and never suggested for removal.
 */
object CopyFinder {

    /** Raise this when the rules change, so stored sets are made again. */
    const val VERSION = 2

    /** [fingerprint] is null for files without text; those only match byte for byte. */
    class Doc(
        val id: Long,
        val name: String,
        val modified: Instant,
        val isFavorite: Boolean,
        /** In a folder another app manages, such as WhatsApp's, rather than one of the user's own. */
        val inAppFolder: Boolean,
        val pageCount: Int,
        val contentHash: String?,
        val fingerprint: TextFingerprint?,
    )

    enum class Match {
        /** The same file, byte for byte. */
        SAME_FILE,

        /** The same words in the same order; the format or layout may differ. */
        SAME_TEXT,

        /** Everything in it is also in the kept file, which has more. */
        PART_OF_KEPT,
    }

    /** [extraWords]: how many words the kept file has beyond this one. */
    data class Copy(val id: Long, val match: Match, val extraWords: Int)

    data class CopySet(val keepId: Long, val copies: List<Copy>)

    data class Result(val copies: List<CopySet>, val similar: List<List<Long>>)

    /**
     * [readWords] returns a file's words again, for the few files whose
     * fingerprints are alike. Returns null if [shouldStop] says so midway.
     */
    suspend fun find(docs: List<Doc>, shouldStop: () -> Boolean = { false }, readWords: suspend (Long) -> List<String>): Result? {
        val withText = docs.filter { (it.fingerprint?.wordCount ?: 0) >= MIN_WORDS }
        val byText = withText.groupBy { it.fingerprint!!.key }
        val alike = compare(byText.values.map { it.first() }, shouldStop, readWords) ?: return null
        val byHash = docs.filter { it.contentHash != null }.groupBy { it.contentHash }

        val unplaced = docs.mapTo(HashSet()) { it.id }
        val copies = ArrayList<CopySet>()
        val kept = ArrayList<Doc>()
        for (first in docs.sortedWith(KEEP_FIRST)) {
            if (first.id !in unplaced) continue
            val keep = if (first.inAppFolder && !first.isFavorite) ownCopyOf(first, byHash, byText, unplaced) ?: first else first
            unplaced -= keep.id
            val key = keep.fingerprint?.key
            val candidates = LinkedHashSet<Doc>()
            if (keep.contentHash != null) candidates += byHash.getValue(keep.contentHash)
            if (key != null) {
                candidates += byText[key].orEmpty()
                alike[key].orEmpty().keys.forEach { candidates += byText.getValue(it) }
            }
            val covered = candidates.filter { it.id in unplaced }.mapNotNull { other -> copyOf(keep, other, alike) }
            covered.forEach { unplaced -= it.id }
            if (covered.isNotEmpty()) copies += CopySet(keep.id, covered)
            kept += keep
        }
        return Result(copies, similarSets(kept, alike))
    }

    /** The best file in the user's own folders that is every bit as complete as [doc], if there is one. */
    private fun ownCopyOf(doc: Doc, byHash: Map<String?, List<Doc>>, byText: Map<String, List<Doc>>, unplaced: Set<Long>): Doc? {
        val sameFile = doc.contentHash?.let(byHash::get).orEmpty()
        val sameText = doc.fingerprint?.key?.let(byText::get).orEmpty().filter { it.pageCount == doc.pageCount }
        return (sameFile + sameText).filter { it.id in unplaced && !it.inAppFolder }.minWithOrNull(KEEP_FIRST)
    }

    /** How [other] is covered by [keep], or null if removing it would lose something. */
    private fun copyOf(keep: Doc, other: Doc, alike: Map<String, Map<String, Difference>>): Copy? {
        if (keep.contentHash != null && keep.contentHash == other.contentHash) return Copy(other.id, Match.SAME_FILE, 0)
        // More pages with no more words means pictures the kept file lacks.
        if (other.pageCount > keep.pageCount) return null
        val keepKey = keep.fingerprint?.key ?: return null
        val otherKey = other.fingerprint?.key ?: return null
        if (keepKey == otherKey) return Copy(other.id, Match.SAME_TEXT, 0)
        val difference = alike[keepKey]?.get(otherKey) ?: return null
        return if (difference.onlyInOther == 0) Copy(other.id, Match.PART_OF_KEPT, difference.onlyInThis) else null
    }

    private class Difference(val onlyInThis: Int, val onlyInOther: Int)

    /** Every pair of different texts that share at least [MIN_JACCARD] of their five-word runs, from both sides. */
    private suspend fun compare(
        texts: List<Doc>,
        shouldStop: () -> Boolean,
        readWords: suspend (Long) -> List<String>,
    ): Map<String, Map<String, Difference>>? {
        class Text(words: List<String>) {
            val shingles = TextFingerprint.shingles(words)
            val counts = words.groupingBy { it }.eachCount()
        }

        val cache = object : LinkedHashMap<Int, Text>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Text>) = size > CACHED_TEXTS
        }
        suspend fun text(i: Int): Text = cache[i] ?: Text(readWords(texts[i].id).map { it.lowercase() }).also { cache[i] = it }

        val found = HashMap<String, MutableMap<String, Difference>>()
        for ((i, j) in candidatePairs(texts)) {
            if (shouldStop()) return null
            val a = text(i)
            val b = text(j)
            val shared = a.shingles.count { it in b.shingles }
            if (shared < MIN_JACCARD * (a.shingles.size + b.shingles.size - shared)) continue
            val onlyInA = a.counts.entries.sumOf { (word, n) -> maxOf(0, n - (b.counts[word] ?: 0)) }
            val onlyInB = b.counts.entries.sumOf { (word, n) -> maxOf(0, n - (a.counts[word] ?: 0)) }
            val keyA = texts[i].fingerprint!!.key
            val keyB = texts[j].fingerprint!!.key
            found.getOrPut(keyA, ::HashMap)[keyB] = Difference(onlyInA, onlyInB)
            found.getOrPut(keyB, ::HashMap)[keyA] = Difference(onlyInB, onlyInA)
        }
        return found
    }

    /** Locality-sensitive hashing: texts are worth comparing if four neighbouring hashes agree anywhere. */
    private fun candidatePairs(texts: List<Doc>): List<Pair<Int, Int>> {
        val pairs = HashSet<Pair<Int, Int>>()
        for (band in 0 until TextFingerprint.HASHES / BAND_ROWS) {
            texts.indices
                .groupBy { i -> texts[i].fingerprint!!.minHash.let { hash -> List(BAND_ROWS) { hash[band * BAND_ROWS + it] } } }
                .values.filter { it.size > 1 }
                .forEach { bucket -> for (a in bucket.indices) for (b in a + 1 until bucket.size) pairs += bucket[a] to bucket[b] }
        }
        return pairs.sortedWith(compareBy({ it.first }, { it.second }))
    }

    /** Kept files whose texts are nearly the same, directly or through one another. */
    private fun similarSets(kept: List<Doc>, alike: Map<String, Map<String, Difference>>): List<List<Long>> {
        val byKey = kept.filter { (it.fingerprint?.wordCount ?: 0) >= MIN_WORDS }.groupBy { it.fingerprint!!.key }
        val seen = HashSet<String>()
        return byKey.keys.mapNotNull { start ->
            if (!seen.add(start)) return@mapNotNull null
            val keys = arrayListOf(start)
            var next = 0
            while (next < keys.size) {
                alike[keys[next++]].orEmpty().keys.filter { it in byKey && seen.add(it) }.forEach { keys += it }
            }
            keys.flatMap { byKey.getValue(it) }.map { it.id }.takeIf { it.size > 1 }
        }
    }

    /** Favorites first, then the newest, then the longest. */
    private val KEEP_FIRST = compareByDescending<Doc> { it.isFavorite }
        .thenByDescending { it.modified }
        .thenByDescending { it.fingerprint?.wordCount ?: 0 }
        .thenBy { it.name.length }
        .thenBy { it.id }

    /** A cover sheet with less text than this is mostly template. */
    const val MIN_WORDS = 50
    private const val MIN_JACCARD = 0.85
    private const val BAND_ROWS = 4
    private const val CACHED_TEXTS = 32
}
