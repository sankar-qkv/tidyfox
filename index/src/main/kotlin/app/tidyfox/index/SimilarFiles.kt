package app.tidyfox.index

import app.tidyfox.analyzers.group.dot
import app.tidyfox.core.db.GroupIndex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** "More like this": the files closest in meaning to one file. */
class SimilarFiles internal constructor(private val groups: GroupIndex, private val dispatcher: CoroutineDispatcher) {

    /**
     * Up to [limit] file ids, closest first. Leaves out [except] (copies,
     * which are shown on their own) and lists other files that are copies of
     * each other only once.
     */
    suspend fun of(fileId: Long, except: Set<Long> = emptySet(), limit: Int = LIMIT): List<Long> = withContext(dispatcher) {
        val vectors = groups.vectors()
        val target = vectors[fileId] ?: return@withContext emptyList()
        val picked = ArrayList<FloatArray>()
        vectors.asSequence()
            .filter { (id, _) -> id != fileId && id !in except }
            .map { (id, vector) -> Triple(id, vector, dot(target, vector)) }
            .filter { it.third >= MIN_SIMILARITY }
            .sortedByDescending { it.third }
            .filter { (_, vector, _) -> (picked.none { dot(it, vector) > SAME }).also { if (it) picked += vector } }
            .take(limit)
            .map { it.first }
            .toList()
    }

    private companion object {
        const val LIMIT = 10

        /** Zero is as alike as any two files in the library. */
        const val MIN_SIMILARITY = 0.25f
        const val SAME = 0.999f
    }
}
