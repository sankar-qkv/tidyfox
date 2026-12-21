package app.tidyfox.core.db.journal

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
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

    @Query("SELECT * FROM action_journal WHERE target = :target AND state = :state ORDER BY id")
    suspend fun inState(target: JournalTarget, state: JournalState): List<JournalEntity>

    /** Newest batch first; rows within a batch in the order they were written. */
    @Query(
        """
        SELECT * FROM action_journal
        WHERE target = :target AND type = :type AND state = :state
        ORDER BY applied_at DESC, batch_id, id
        """,
    )
    fun observe(target: JournalTarget, type: ActionType, state: JournalState): Flow<List<JournalEntity>>

    /** Every row of [target] whose batch was applied (or undone), newest batch first: the history screen. */
    @Query(
        """
        SELECT * FROM action_journal
        WHERE target = :target AND state IN (:states)
        ORDER BY applied_at DESC, batch_id, id
        """,
    )
    fun observeStates(target: JournalTarget, states: List<JournalState>): Flow<List<JournalEntity>>
}
