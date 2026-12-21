package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.db.journal.JournalEntity
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant

internal class RoomActionJournal(private val db: TidyfoxDatabase) : ActionJournal {

    private val dao = db.journalDao()

    override suspend fun insert(entries: List<JournalEntry>): List<JournalEntry> {
        if (entries.isEmpty()) return emptyList()
        return db.withTransaction {
            val ids = dao.insert(entries.map { it.copy(id = 0).toEntity() })
            entries.zip(ids) { entry, id -> entry.copy(id = id) }
        }
    }

    override suspend fun update(entries: List<JournalEntry>) {
        if (entries.isEmpty()) return
        require(entries.all { it.id > 0 }) { "Only saved journal rows can be updated" }
        db.withTransaction { dao.update(entries.map { it.toEntity() }) }
    }

    override suspend fun batch(batchId: String): List<JournalEntry> = dao.batch(batchId).map { it.toModel() }

    override suspend fun inState(target: JournalTarget, state: JournalState): List<JournalEntry> =
        dao.inState(target, state).map { it.toModel() }

    override fun observe(target: JournalTarget, type: ActionType, state: JournalState): Flow<List<JournalEntry>> =
        dao.observe(target, type, state).map { rows -> rows.map { it.toModel() } }

    override fun observe(target: JournalTarget, states: Set<JournalState>): Flow<List<JournalEntry>> =
        dao.observeStates(target, states.toList()).map { rows -> rows.map { it.toModel() } }
}

internal fun JournalEntry.toEntity() = JournalEntity(
    id = id,
    batchId = batchId,
    type = type,
    target = target,
    mediaId = mediaId,
    uri = uri,
    fileId = fileId,
    displayName = displayName,
    relativePath = relativePath,
    afterDisplayName = afterDisplayName,
    afterRelativePath = afterRelativePath,
    beforePath = beforePath,
    afterPath = afterPath,
    archivePath = archivePath,
    archiveEntry = archiveEntry,
    restoredPath = restoredPath,
    sha256 = sha256,
    dateModified = dateModified?.toEpochMilli(),
    sizeBytes = sizeBytes,
    reason = reason,
    state = state,
    createdAt = createdAt.toEpochMilli(),
    appliedAt = appliedAt?.toEpochMilli(),
    undoneAt = undoneAt?.toEpochMilli(),
)

internal fun JournalEntity.toModel() = JournalEntry(
    id = id,
    batchId = batchId,
    type = type,
    target = target,
    mediaId = mediaId,
    uri = uri,
    fileId = fileId,
    displayName = displayName,
    relativePath = relativePath,
    afterDisplayName = afterDisplayName,
    afterRelativePath = afterRelativePath,
    beforePath = beforePath,
    afterPath = afterPath,
    archivePath = archivePath,
    archiveEntry = archiveEntry,
    restoredPath = restoredPath,
    sha256 = sha256,
    dateModified = dateModified?.let(Instant::ofEpochMilli),
    sizeBytes = sizeBytes,
    reason = reason,
    state = state,
    createdAt = Instant.ofEpochMilli(createdAt),
    appliedAt = appliedAt?.let(Instant::ofEpochMilli),
    undoneAt = undoneAt?.let(Instant::ofEpochMilli),
)
