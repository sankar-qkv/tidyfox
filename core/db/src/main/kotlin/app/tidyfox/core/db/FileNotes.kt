package app.tidyfox.core.db

import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.IndexedDoc
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/** What Tidyfox asked about files and what the user answered. Nothing here changes a file. */
interface FileNotes {

    /** Live files with a note, newest first; updates live. */
    fun observe(): Flow<List<NotedFile>>

    /** Records that these files just arrived, so the user can be asked about them. */
    suspend fun notice(ids: Collection<Long>, at: Instant)

    /** The user does not want to say more about a new file. */
    suspend fun dismissNew(id: Long)

    /** Sets, moves or (with null) removes the day the user may be done with a file. */
    suspend fun keepUntil(id: Long, day: LocalDate?)

    /** The user has been told once that these files reached their day. */
    suspend fun markReminded(ids: Collection<Long>)

    /** Stops suggesting another name for a file. */
    suspend fun keepName(id: Long)

    /** Ids only grow, so files found later always have a higher one. 0 when there are no files. */
    suspend fun newestFileId(): Long

    /** Live files with a higher id than [id], oldest first. */
    suspend fun filesAfter(id: Long): List<FileItem>
}

/** One file with its note. [noticedAt] is null once the user has answered. */
data class NotedFile(
    val item: IndexedDoc,
    val noticedAt: Instant? = null,
    val keepUntil: LocalDate? = null,
    /** The file changed after its day was set, so the user may still be working on it. */
    val changedSinceSet: Boolean = false,
    val isReminded: Boolean = false,
    val keepsName: Boolean = false,
) {
    fun isDue(today: LocalDate): Boolean = keepUntil != null && !keepUntil.isAfter(today)
}
