package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.index.ChunkEntity
import app.tidyfox.core.db.index.DocEntity
import app.tidyfox.core.db.index.FileWithDoc
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class RoomTextIndex(private val db: TidyfoxDatabase) : TextIndex {

    private val dao = db.textDao()

    override suspend fun nextPending(limit: Int): List<FileItem> = dao.pending(limit).map { it.toModel() }

    override suspend fun claim(file: FileItem): Boolean =
        dao.claim(file.id, file.sizeBytes, file.dateModified.toEpochMilli()) == 1

    override suspend fun giveUp(file: FileItem) = dao.setAttempts(file.id, TextIndex.MAX_READ_ATTEMPTS)

    override suspend fun requeueInterrupted(): Int = dao.requeueInterrupted(TextIndex.MAX_READ_ATTEMPTS)

    override suspend fun nextNeedingOcr(limit: Int): List<FileItem> =
        dao.needingOcr(limit, TextIndex.MAX_READ_ATTEMPTS).map { it.toModel() }

    override suspend fun needingOcrCount(): Int = dao.needingOcrCount(TextIndex.MAX_READ_ATTEMPTS)

    override suspend fun claimOcr(file: FileItem): Boolean =
        dao.claimOcr(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), TextIndex.MAX_READ_ATTEMPTS) == 1

    override suspend fun releaseOcr(file: FileItem) = dao.uncountAttempt(file.id)

    override suspend fun giveUpOcr(file: FileItem) = dao.setAttempts(file.id, TextIndex.MAX_READ_ATTEMPTS)

    override suspend fun saveOcr(file: FileItem, doc: DocText, chunks: List<TextChunk>): Boolean = db.withTransaction {
        val updated = dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.NEEDS_OCR, IndexStatus.DONE)
        if (updated == 0) return@withTransaction false
        dao.setAttempts(file.id, 0)
        dao.deleteChunks(listOf(file.id))
        dao.upsertDoc(doc.toEntity(file.id))
        if (chunks.isNotEmpty()) dao.insertChunks(chunks.map { it.toEntity(file.id) })
        true
    }

    override suspend fun release(file: FileItem) = db.withTransaction {
        val released = dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.FAILED, IndexStatus.PENDING)
        // Android stopping the job (heat, the time limit) is no fault of the file.
        if (released == 1) dao.uncountAttempt(file.id)
    }

    override suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus): Boolean {
        require(status in SAVED_STATES) { "Not a result status: $status" }
        return db.withTransaction {
            val updated = dao.setStatusIf(file.id, file.sizeBytes, file.dateModified.toEpochMilli(), IndexStatus.FAILED, status)
            if (updated == 0) return@withTransaction false
            dao.setAttempts(file.id, 0)
            dao.deleteChunks(listOf(file.id))
            dao.upsertDoc(doc.toEntity(file.id))
            if (chunks.isNotEmpty()) dao.insertChunks(chunks.map { it.toEntity(file.id) })
            true
        }
    }

    override fun observeProgress(): Flow<IndexProgress> =
        dao.observeStatusCounts().map { rows -> IndexProgress(rows.associate { it.status to it.fileCount }) }

    override fun observeIndexed(limit: Int): Flow<List<IndexedDoc>> = dao.observeIndexed(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeDocuments(limit: Int): Flow<List<IndexedDoc>> = dao.observeDocuments(limit).map { rows -> rows.map { it.toModel() } }

    override fun observeFile(fileId: Long): Flow<IndexedDoc?> = dao.observeFile(fileId).map { it?.toModel() }

    override suspend fun doc(fileId: Long): DocText? = dao.doc(fileId)?.toModel()

    override suspend fun chunks(fileId: Long): List<TextChunk> =
        dao.chunks(fileId).map { TextChunk(it.page, it.ordinal, it.text, it.tokenCount) }

    override suspend fun requeueOutdated(version: Int): Int = dao.requeueOutdated(version)

    override suspend fun requeueOutdated(version: Int, exts: Set<String>): Int = dao.requeueOutdatedOf(version, exts)

    override suspend fun needsLabels(): Boolean = dao.unlabelledCount() > 0

    override suspend fun labelInputs(): List<LabelInput> = dao.labelRows().map { row ->
        LabelInput(row.fileId, row.name, row.pageCount, row.charCount, decodeCandidates(row.titleCandidates))
    }

    override suspend fun saveLabels(labels: List<DocLabel>) {
        db.withTransaction {
            for (label in labels) {
                dao.setTitle(label.fileId, label.title, label.titleSource.name)
                label.keyPhrases?.let { dao.setKeyPhrases(label.fileId, it.joinToString("\n")) }
            }
        }
    }

    private companion object {
        val SAVED_STATES = setOf(IndexStatus.TEXT, IndexStatus.NEEDS_OCR, IndexStatus.SKIPPED)
    }
}

private fun FileWithDoc.toModel() = IndexedDoc(file.toModel(), doc?.toModel())

private fun DocText.toEntity(fileId: Long) = DocEntity(
    fileId = fileId,
    pageCount = pageCount,
    hasTextLayer = hasTextLayer,
    ocrPages = ocrPages.joinToString(","),
    title = title,
    titleSource = titleSource?.name,
    titleCandidates = encodeCandidates(titleCandidates),
    // Null until the labelling job has seen the whole library.
    keyPhrases = null,
    language = null,
    summary = null,
    charCount = charCount,
    extractorVersion = extractorVersion,
    extractedAt = extractedAt.toEpochMilli(),
    extractMillis = extractMillis,
)

internal fun DocEntity.toModel() = DocText(
    pageCount = pageCount,
    ocrPages = parsePages(ocrPages),
    title = title,
    titleSource = titleSource?.let { name -> TitleSource.entries.firstOrNull { it.name == name } },
    titleCandidates = decodeCandidates(titleCandidates),
    keyPhrases = keyPhrases?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
    charCount = charCount,
    extractorVersion = extractorVersion,
    extractedAt = Instant.ofEpochMilli(extractedAt),
    extractMillis = extractMillis,
)

private fun TextChunk.toEntity(fileId: Long) = ChunkEntity(0, fileId, page, ordinal, text, tokenCount)

private fun parsePages(csv: String): List<Int> = csv.split(',').mapNotNull { it.trim().toIntOrNull() }

/** One "SOURCE<tab>text" per line; titles are single-line, so neither separator occurs in one. */
internal fun encodeCandidates(candidates: List<TitleCandidate>): String =
    candidates.joinToString("\n") { "${it.source.name}\t${it.text.replace(Regex("""\s+"""), " ")}" }

internal fun decodeCandidates(encoded: String?): List<TitleCandidate> = encoded.orEmpty().lines().mapNotNull { line ->
    val source = TitleSource.entries.firstOrNull { it.name == line.substringBefore('\t') } ?: return@mapNotNull null
    TitleCandidate(line.substringAfter('\t'), source)
}
