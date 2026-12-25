package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.index.ChunkEntity
import app.tidyfox.core.db.index.ChunkVecEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class RoomSearchIndex(private val db: TidyfoxDatabase) : SearchIndex {

    private val dao = db.searchDao()

    override suspend fun nextFileWithoutVectors(): Long? = dao.nextFileWithoutVectors()

    override suspend fun copyVectorsFromCopies(fileId: Long): Int = db.withTransaction {
        val before = dao.vectorCount(fileId)
        dao.copyVectorsFromCopies(fileId)
        dao.vectorCount(fileId) - before
    }

    override suspend fun chunksWithoutVectors(fileId: Long, limit: Int): List<SearchChunk> =
        dao.chunksWithoutVectors(fileId, limit).map { it.toModel() }

    /** A file read again meanwhile has new chunks; vectors for the old ones are dropped. */
    override suspend fun saveVectors(vectors: List<ChunkVector>) = db.withTransaction {
        val alive = dao.existing(vectors.map { it.chunkId }).toSet()
        dao.insertVectors(vectors.filter { it.chunkId in alive }.map { ChunkVecEntity(it.chunkId, it.vector, it.scale) })
    }

    override fun observeVectorProgress(): Flow<VectorProgress> =
        dao.observeProgress().map { VectorProgress(it.done, it.total) }.distinctUntilChanged()

    override suspend fun vectorStamp(): VectorStamp = dao.stamp().let { VectorStamp(it.count, it.lastChunkId) }

    override suspend fun vectors(afterChunkId: Long, limit: Int): List<ChunkVector> =
        dao.vectors(afterChunkId, limit).map { ChunkVector(it.chunkId, it.fileId, it.vector, it.scale) }

    override suspend fun keywordMatches(query: String): List<KeywordMatch> =
        dao.matches(query).map { KeywordMatch(it.chunkId, it.fileId, it.matchInfo) }

    override suspend fun chunks(ids: List<Long>): List<SearchChunk> = ids.chunked(MAX_IDS).flatMap { dao.chunks(it) }.map { it.toModel() }

    private fun ChunkEntity.toModel() = SearchChunk(id, fileId, page, text)

    private companion object {
        /** SQLite on Android 11 takes 999 values in one query. */
        const val MAX_IDS = 900
    }
}
