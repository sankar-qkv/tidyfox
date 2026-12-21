package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.index.ChunkEntity
import app.tidyfox.core.db.index.DocEntity
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class RoomTextIndex(private val db: TidyfoxDatabase) : TextIndex {

    private val dao = db.textDao()

    override suspend fun nextPending(limit: Int): List<FileItem> = dao.pending(limit).map { it.toModel() }

    override suspend fun claim(file: FileItem): Boolean =
        dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.PENDING, IndexStatus.FAILED) == 1

    override suspend fun release(file: FileItem) {
        dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.FAILED, IndexStatus.PENDING)
    }

    override suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus): Boolean {
        require(status in SAVED_STATES) { "Not a result status: $status" }
        return db.withTransaction {
            val updated = dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.FAILED, status)
            if (updated == 0) return@withTransaction false
            dao.deleteChunks(listOf(file.id))
            dao.upsertDoc(doc.toEntity(file.id))
            if (chunks.isNotEmpty()) dao.insertChunks(chunks.map { it.toEntity(file.id) })
            true
        }
    }

    override fun observeProgress(): Flow<IndexProgress> =
        dao.observeStatusCounts().map { rows -> IndexProgress(rows.associate { it.status to it.fileCount }) }

    override fun observeIndexed(limit: Int): Flow<List<IndexedDoc>> = dao.observeIndexed(limit).map { rows ->
        rows.map { row ->
            val doc = if (row.pageCount == null) {
                null
            } else {
                DocText(
                    pageCount = row.pageCount,
                    ocrPages = parsePages(row.ocrPages.orEmpty()),
                    title = row.title,
                    charCount = row.charCount ?: 0,
                    extractorVersion = row.extractorVersion ?: 0,
                    extractedAt = Instant.ofEpochMilli(row.extractedAt ?: 0),
                    extractMillis = row.extractMillis ?: 0,
                )
            }
            IndexedDoc(row.file.toModel(), doc)
        }
    }

    override suspend fun doc(fileId: Long): DocText? = dao.doc(fileId)?.toModel()

    override suspend fun chunks(fileId: Long): List<TextChunk> =
        dao.chunks(fileId).map { TextChunk(it.page, it.ordinal, it.text, it.tokenCount) }

    private companion object {
        val SAVED_STATES = setOf(IndexStatus.TEXT, IndexStatus.NEEDS_OCR, IndexStatus.SKIPPED)
    }
}

private fun DocText.toEntity(fileId: Long) = DocEntity(
    fileId = fileId,
    pageCount = pageCount,
    hasTextLayer = hasTextLayer,
    ocrPages = ocrPages.joinToString(","),
    title = title,
    keyPhrases = null,
    language = null,
    summary = null,
    charCount = charCount,
    extractorVersion = extractorVersion,
    extractedAt = extractedAt.toEpochMilli(),
    extractMillis = extractMillis,
)

private fun DocEntity.toModel() = DocText(
    pageCount = pageCount,
    ocrPages = parsePages(ocrPages),
    title = title,
    charCount = charCount,
    extractorVersion = extractorVersion,
    extractedAt = Instant.ofEpochMilli(extractedAt),
    extractMillis = extractMillis,
)

private fun TextChunk.toEntity(fileId: Long) = ChunkEntity(0, fileId, page, ordinal, text, tokenCount)

private fun parsePages(csv: String): List<Int> = csv.split(',').mapNotNull { it.trim().toIntOrNull() }
