package app.tidyfox.core.db

import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import app.tidyfox.core.model.JournalTarget
import kotlinx.coroutines.flow.Flow

/**
 * The undo journal. Only the actions module writes it: rows go in as
 * [JournalState.PENDING] before a change is requested, and are updated once
 * Android reports what actually happened.
 */
interface ActionJournal {

    /** Adds new rows in one transaction and returns them with their ids. */
    suspend fun insert(entries: List<JournalEntry>): List<JournalEntry>

    /** Saves changed rows (matched by id) in one transaction. */
    suspend fun update(entries: List<JournalEntry>)

    /** Every row of one batch. */
    suspend fun batch(batchId: String): List<JournalEntry>

    /** Every row of [target] in [state], oldest first. */
    suspend fun inState(target: JournalTarget, state: JournalState): List<JournalEntry>

    /** Rows of [target] and [type] in [state], newest batch first; updates live. */
    fun observe(target: JournalTarget, type: ActionType, state: JournalState): Flow<List<JournalEntry>>

    /** Rows of [target] in any of [states], newest batch first; updates live. */
    fun observe(target: JournalTarget, states: Set<JournalState>): Flow<List<JournalEntry>>
}
