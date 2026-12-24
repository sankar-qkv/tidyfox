package app.tidyfox.core.db

import kotlinx.coroutines.flow.Flow

/**
 * What search reads and writes: the keyword index over every chunk of text,
 * and one vector per chunk for search by meaning. Only live files (not
 * trashed, not archived) are ever returned.
 *
 * Vectors are filled in by a background job, one file at a time: ask for
 * [nextFileWithoutVectors], reuse a copy's vectors with
 * [copyVectorsFromCopies], then embed what is left. Replacing a file's text
 * deletes its vectors with it, so it simply comes up again.
 */
interface SearchIndex {

    /** The newest live file with text that still misses vectors, or null when all are done. */
    suspend fun nextFileWithoutVectors(): Long?

    /** Reuses the vectors of another file with the same text, chunk by chunk; returns how many were copied. */
    suspend fun copyVectorsFromCopies(fileId: Long): Int

    suspend fun chunksWithoutVectors(fileId: Long, limit: Int): List<SearchChunk>

    suspend fun saveVectors(vectors: List<ChunkVector>)

    fun observeVectorProgress(): Flow<VectorProgress>

    /** Changes whenever vectors were added or removed. */
    suspend fun vectorStamp(): VectorStamp

    /** Vectors in chunk order, after chunk [afterChunkId]. */
    suspend fun vectors(afterChunkId: Long, limit: Int): List<ChunkVector>

    /** Chunks matching a full-text [query], with the counts needed to rank them. */
    suspend fun keywordMatches(query: String): List<KeywordMatch>

    suspend fun chunks(ids: List<Long>): List<SearchChunk>
}

data class SearchChunk(val id: Long, val fileId: Long, val page: Int, val text: String)

/** A vector as signed bytes; multiply by [scale] for the real values. */
class ChunkVector(val chunkId: Long, val fileId: Long, val vector: ByteArray, val scale: Float)

/** SQLite's matchinfo in the "pcnalx" layout: 32-bit integers in the phone's byte order. */
class KeywordMatch(val chunkId: Long, val fileId: Long, val matchInfo: ByteArray)

data class VectorProgress(val done: Int, val total: Int) {
    val isComplete: Boolean get() = done >= total
}

data class VectorStamp(val count: Int, val lastChunkId: Long)
