package app.tidyfox.index

import app.tidyfox.core.db.ChunkVector
import app.tidyfox.core.db.KeywordMatch
import app.tidyfox.core.db.SearchChunk
import app.tidyfox.core.db.SearchIndex
import app.tidyfox.core.db.VectorProgress
import app.tidyfox.core.db.VectorStamp
import kotlinx.coroutines.flow.flowOf
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** SQLite's "pcnalx" record for one column. Each phrase: hits here, hits everywhere, rows with a hit. */
internal fun matchInfo(rows: Int, averageLength: Int, length: Int, vararg phrases: Triple<Int, Int, Int>): ByteArray {
    val values = listOf(phrases.size, 1, rows, averageLength, length) + phrases.flatMap { it.toList() }
    return ByteBuffer.allocate(values.size * 4).order(ByteOrder.nativeOrder()).apply { values.forEach(::putInt) }.array()
}

/** Points along one axis per topic word, so texts on the same topic are close. */
internal class FakeEmbedder(private vararg val topics: Set<String>) : Embedder {
    var passages = 0
    var closed = false

    override fun passage(text: String): Embedding = embed(text).also { passages++ }
    override fun query(text: String): Embedding = embed(text)
    override fun close() {
        closed = true
    }

    private fun embed(text: String): Embedding {
        val words = Query.words(text)
        return Embedding.of(FloatArray(Embedding.SIZE) { axis -> if (axis < topics.size) words.count { it in topics[axis] }.toFloat() else 0.01f })
    }
}

internal class FakeSearchIndex(private val chunks: List<SearchChunk>) : SearchIndex {
    val vectors = sortedMapOf<Long, ChunkVector>()
    var saves = 0

    override suspend fun nextFileWithoutVectors() = chunks.firstOrNull { it.id !in vectors }?.fileId
    override suspend fun copyVectorsFromCopies(fileId: Long) = 0
    override suspend fun chunksWithoutVectors(fileId: Long, limit: Int) = chunks.filter { it.fileId == fileId && it.id !in vectors }.take(limit)
    override suspend fun saveVectors(vectors: List<ChunkVector>) {
        saves++
        vectors.forEach { this.vectors[it.chunkId] = it }
    }

    override fun observeVectorProgress() = flowOf(VectorProgress(vectors.size, chunks.size))
    override suspend fun vectorStamp() = VectorStamp(vectors.size, vectors.keys.lastOrNull() ?: 0)
    override suspend fun vectors(afterChunkId: Long, limit: Int) = vectors.values.filter { it.chunkId > afterChunkId }.take(limit)
    override suspend fun chunks(ids: List<Long>) = chunks.filter { it.id in ids }

    override suspend fun keywordMatches(query: String): List<KeywordMatch> {
        val words = query.split(" OR ").map { it.trim('"') }
        fun hits(chunk: SearchChunk, word: String) =
            Query.words(chunk.text).count { if (word.endsWith("*")) it.startsWith(word.dropLast(1)) else it == word }
        return chunks.filter { chunk -> words.any { hits(chunk, it) > 0 } }.map { chunk ->
            val phrases = words.map { w -> Triple(hits(chunk, w), chunks.sumOf { hits(it, w) }, chunks.count { hits(it, w) > 0 }) }
            KeywordMatch(chunk.id, chunk.fileId, matchInfo(chunks.size, 5, Query.words(chunk.text).size, *phrases.toTypedArray()))
        }
    }
}
