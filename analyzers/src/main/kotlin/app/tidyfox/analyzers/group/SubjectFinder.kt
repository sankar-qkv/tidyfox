package app.tidyfox.analyzers.group

import java.time.Instant

/**
 * Finds the subjects in a library: files about the same thing, from the
 * same stretch of time. Files that fit nowhere, and scans whose text is too
 * garbled to judge, stay out.
 */
object SubjectFinder {

    /** Raise this when the rules change, so stored groups are made again. */
    const val VERSION = 1

    /** Copies of one text share a [textKey]; they count once and stay together. */
    class Doc(val id: Long, val vector: FloatArray, val modified: Instant, val words: WordProfile, val textKey: String)

    /** [named] is the id of the user-named group this one continues, or null. */
    data class Subject(val name: String, val memberIds: List<Long>, val named: Long?)

    /** [vectors] holds each readable file's vector, ready to compare with [dot]. */
    class Result(val subjects: List<Subject>, val vectors: Map<Long, FloatArray>)

    /**
     * [named] maps a user-named group to its files. Those stay together
     * whatever the similarity says, and new files that fit join them.
     * Returns null if [shouldStop] says so midway.
     */
    fun find(docs: List<Doc>, named: Map<Long, Set<Long>> = emptyMap(), shouldStop: () -> Boolean = { false }): Result? {
        val texts = docs.groupBy { it.textKey }.values.map { copies -> copies.sortedBy { it.modified } }
        val pinnedIds = named.values.flatten().toSet()
        val readable = Readability(texts.map { it.first().words })
        val used = texts.filter { copies -> readable.isReadable(copies.first().words) || copies.any { it.id in pinnedIds } }
        val vectors = centred(used.map { it.first().vector })

        val pins = named.entries.toList()
        val pinned = pins.map { (_, ids) -> used.indices.filter { i -> used[i].any { it.id in ids } } }
        val clusters = Clustering.cluster(vectors, MIN_SIMILARITY, pinned, shouldStop)
        if (shouldStop()) return null

        class Part(val texts: List<List<Doc>>, val named: Long?)
        val parts = clusters.flatMap { cluster ->
            val ids = cluster.pin?.let { pins[it].value }.orEmpty()
            val isPinned = { copies: List<Doc> -> copies.any { it.id in ids } }
            TimeSplit.split(cluster.members.map(used::get), MIN_FILES, { it.first().modified }, isPinned)
                .map { part -> Part(part, if (part.any(isPinned)) pins[checkNotNull(cluster.pin)].key else null) }
        }.filter { it.named != null || it.texts.size >= MIN_FILES }

        val names = SubjectNames.name(parts.map { part -> part.texts.map { it.first().words } }, readable::isCommon)
        val subjects = parts.zip(names) { part, name -> Subject(name, part.texts.flatten().map { it.id }, part.named) }
        return Result(
            subjects = subjects.filter { it.named != null || it.name.isNotEmpty() },
            vectors = used.flatMapIndexed { i, copies -> copies.map { it.id to vectors[i] } }.toMap(),
        )
    }

    /** Average similarity, after centring, that two groups need to become one. */
    private const val MIN_SIMILARITY = 0.30f

    /** Fewer files than this are not worth calling a subject. */
    private const val MIN_FILES = 3
}

/** Tells text from the noise OCR makes of handwriting: real words turn up in other files too. */
private class Readability(library: List<WordProfile>) {
    private val size = library.size
    private val filesWith = HashMap<Int, Int>().apply {
        library.forEach { file -> file.countByHash.keys.forEach { merge(it, 1, Int::plus) } }
    }

    private val knownFrom = (size / 100).coerceIn(2, 5)

    fun isReadable(file: WordProfile): Boolean {
        if (file.wordCount == 0 || file.wordShare < MIN_WORD_SHARE) return false
        // A handful of files says too little about which words are real.
        if (size < MIN_LIBRARY) return true
        val known = file.countByHash.entries.sumOf { (word, n) -> if ((filesWith[word] ?: 0) >= knownFrom) n else 0 }
        return known.toDouble() / file.wordCount >= MIN_KNOWN_SHARE
    }

    /** A word in this many files names no subject. */
    fun isCommon(word: String): Boolean = size >= MIN_LIBRARY && (filesWith[word.hashCode()] ?: 0) > size * COMMON_SHARE

    private companion object {
        const val MIN_LIBRARY = 50
        const val MIN_WORD_SHARE = 0.3
        const val MIN_KNOWN_SHARE = 0.6
        const val COMMON_SHARE = 0.35
    }
}
