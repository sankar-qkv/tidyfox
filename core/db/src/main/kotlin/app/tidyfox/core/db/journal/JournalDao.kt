package app.tidyfox.core.db.journal

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalState
import kotlinx.coroutines.flow.Flow

@Dao
internal interface JournalDao {

    @Insert
    suspend fun insert(entries: List<JournalEntity>): List<Long>

    @Update
    suspend fun update(entries: List<JournalEntity>)

    @Query("SELECT * FROM action_journal WHERE batch_id = :batchId ORDER BY id")
    suspend fun batch(batchId: String): List<JournalEntity>

    @Query("SELECT * FROM action_journal WHERE id IN (:ids) ORDER BY id")
    suspend fun byIds(ids: List<Long>): List<JournalEntity>

    @Query("SELECT * FROM action_journal WHERE state = :state ORDER BY id")
    suspend fun inState(state: JournalState): List<JournalEntity>

    /** Newest batch first; rows within a batch in the order they were written. */
    @Query(
        """
        SELECT * FROM action_journal
        WHERE type = :type AND state = :state
        ORDER BY applied_at DESC, batch_id, id
        """,
    )
    fun observe(type: ActionType, state: JournalState): Flow<List<JournalEntity>>
}
