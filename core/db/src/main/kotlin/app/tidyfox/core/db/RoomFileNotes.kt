package app.tidyfox.core.db

import androidx.room.withTransaction
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate

internal class RoomFileNotes(private val db: TidyfoxDatabase) : FileNotes {

    private val dao = db.noteDao()

    override fun observe(): Flow<List<NotedFile>> = dao.observeLive().map { rows ->
        rows.map { row ->
            NotedFile(
                item = IndexedDoc(row.file.toModel(), row.doc?.toModel()),
                noticedAt = row.note.noticedAt?.let(Instant::ofEpochMilli),
                keepUntil = row.note.keepUntil?.let(LocalDate::ofEpochDay),
                changedSinceSet = row.note.modifiedWhenSet != null && row.note.modifiedWhenSet != row.file.dateModified,
                isReminded = row.note.isReminded,
                keepsName = row.note.keepsName,
            )
        }
    }

    override suspend fun notice(ids: Collection<Long>, at: Instant) = change(ids) { dao.setNoticed(it, at.toEpochMilli()) }

    override suspend fun dismissNew(id: Long) = change(listOf(id)) { dao.setNoticed(it, null) }

    override suspend fun keepUntil(id: Long, day: LocalDate?) = change(listOf(id)) { dao.setKeepUntil(id, day?.toEpochDay()) }

    override suspend fun markReminded(ids: Collection<Long>) = change(ids) { dao.setReminded(it) }

    override suspend fun keepName(id: Long) = change(listOf(id)) { dao.setKeepsName(id) }

    override suspend fun newestFileId(): Long = dao.newestFileId()

    override suspend fun filesAfter(id: Long): List<FileItem> = dao.filesAfter(id).map { it.toModel() }

    private suspend fun change(ids: Collection<Long>, update: suspend (List<Long>) -> Unit) = db.withTransaction {
        ids.chunked(SQL_CHUNK).forEach { chunk ->
            dao.ensure(chunk)
            update(chunk)
        }
    }

    private companion object {
        const val SQL_CHUNK = 900
    }
}
