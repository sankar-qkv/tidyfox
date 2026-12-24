package app.tidyfox.index

import app.tidyfox.core.db.ChunkVector
import app.tidyfox.core.db.SearchIndex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Gives every chunk of text its vector, newest files first. Saves every few
 * chunks, so when Android stops the job almost nothing is done twice.
 */
class VectorBuilder internal constructor(
    private val index: SearchIndex,
    private val embedder: Embedder,
    private val dispatcher: CoroutineDispatcher,
) {
    /**
     * Returns how many chunks were embedded (copies of a file reuse its vectors
     * and are not counted). [rest] runs after each saved batch and may pause.
     */
    suspend fun build(shouldStop: () -> Boolean = { false }, rest: suspend () -> Unit = {}): Int = withContext(dispatcher) {
        try {
            embedMissing(shouldStop, rest)
        } finally {
            embedder.close()
        }
    }

    private suspend fun embedMissing(shouldStop: () -> Boolean, rest: suspend () -> Unit): Int {
        var embedded = 0
        while (!shouldStop()) {
            val file = index.nextFileWithoutVectors() ?: break
            index.copyVectorsFromCopies(file)
            while (!shouldStop()) {
                val chunks = index.chunksWithoutVectors(file, BATCH)
                if (chunks.isEmpty()) break
                val vectors = ArrayList<ChunkVector>(chunks.size)
                for (chunk in chunks) {
                    if (shouldStop()) break
                    val embedding = embedder.passage(chunk.text)
                    vectors += ChunkVector(chunk.id, chunk.fileId, embedding.vector, embedding.scale)
                }
                index.saveVectors(vectors)
                embedded += vectors.size
                rest()
            }
        }
        return embedded
    }

    private companion object {
        const val BATCH = 16
    }
}
