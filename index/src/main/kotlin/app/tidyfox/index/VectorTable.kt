package app.tidyfox.index

import app.tidyfox.core.db.SearchIndex
import app.tidyfox.core.db.VectorStamp

/**
 * Every chunk's vector in one block of memory (about 13 MB for 35,000
 * chunks), compared one by one. That takes tens of milliseconds, so there is
 * no need for a vector database.
 */
internal class VectorTable private constructor(
    private val stamp: VectorStamp,
    private val vectors: ByteArray,
    private val scales: FloatArray,
    private val chunkIds: LongArray,
    private val fileIds: LongArray,
) {
    val isEmpty: Boolean get() = chunkIds.isEmpty()

    data class Hit(val fileId: Long, val chunkId: Long, val similarity: Float)

    /** The best chunk of every file, closest in meaning first. */
    fun closest(query: Embedding): List<Hit> {
        val best = HashMap<Long, Hit>()
        for (row in chunkIds.indices) {
            var dot = 0
            val offset = row * Embedding.SIZE
            for (i in 0 until Embedding.SIZE) dot += vectors[offset + i] * query.vector[i]
            val similarity = dot * scales[row] * query.scale
            val known = best[fileIds[row]]
            if (known == null || similarity > known.similarity) best[fileIds[row]] = Hit(fileIds[row], chunkIds[row], similarity)
        }
        return best.values.sortedByDescending { it.similarity }
    }

    companion object {
        /** Returns [current] if nothing changed since it was loaded. */
        suspend fun load(index: SearchIndex, current: VectorTable?): VectorTable {
            val stamp = index.vectorStamp()
            if (current?.stamp == stamp) return current
            val vectors = ByteArray(stamp.count * Embedding.SIZE)
            val scales = FloatArray(stamp.count)
            val chunkIds = LongArray(stamp.count)
            val fileIds = LongArray(stamp.count)
            var row = 0
            var after = 0L
            while (row < stamp.count) {
                val part = index.vectors(after, PART)
                if (part.isEmpty()) break
                for (item in part) {
                    if (row == stamp.count) break
                    // A vector of another size was made by another model.
                    if (item.vector.size == Embedding.SIZE) {
                        item.vector.copyInto(vectors, row * Embedding.SIZE)
                        scales[row] = item.scale
                        chunkIds[row] = item.chunkId
                        fileIds[row] = item.fileId
                        row++
                    }
                    after = item.chunkId
                }
            }
            return VectorTable(stamp, vectors, scales, chunkIds.copyOf(row), fileIds.copyOf(row))
        }

        private const val PART = 2_000
    }
}
