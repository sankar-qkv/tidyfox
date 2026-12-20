package app.tidyfox.actions

import app.tidyfox.actions.mediastore.MediaStoreGateway
import app.tidyfox.core.db.ActionJournal
import app.tidyfox.core.db.MediaIndex
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import app.tidyfox.core.model.JournalState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.util.UUID

/**
 * Trash and restore through MediaStore, journaled.
 *
 * The order is always: journal as PENDING, then ask Android, then record
 * what MediaStore reports actually happened. Results are never assumed from
 * the dialog's answer alone. One mutex serializes every journal change.
 */
internal class JournaledActionExecutor(
    private val gateway: MediaStoreGateway,
    private val journal: ActionJournal,
    private val index: MediaIndex,
    private val clock: Clock,
    private val ioDispatcher: CoroutineDispatcher,
) : ActionExecutor {

    private val mutex = Mutex()

    /** Batches whose Android dialog is open right now; [reconcile] must not settle them early. */
    private val awaitingConsent = mutableSetOf<String>()

    override suspend fun startTrash(plan: ActionPlan, secondConfirmationGiven: Boolean): TrashStart = locked {
        when (val verdict = SafetyRules.check(plan, secondConfirmationGiven)) {
            is SafetyVerdict.Refused -> TrashStart.Refused(verdict.violations)
            is SafetyVerdict.NeedsSecondConfirmation ->
                TrashStart.NeedsSecondConfirmation(verdict.fileCount, verdict.totalBytes)
            SafetyVerdict.Allowed -> {
                val batchId = UUID.randomUUID().toString()
                val now = clock.instant()
                val entries = journal.insert(
                    plan.items.map { planned ->
                        JournalEntry(
                            batchId = batchId,
                            type = ActionType.TRASH,
                            mediaId = planned.item.id,
                            uri = planned.item.uri,
                            displayName = planned.item.displayName,
                            relativePath = planned.item.relativePath,
                            sizeBytes = planned.item.sizeBytes,
                            reason = planned.reason,
                            state = JournalState.PENDING,
                            createdAt = now,
                        )
                    },
                )
                val sender = try {
                    gateway.trashRequest(entries.map { it.uri }, trash = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No dialog could be shown, so nothing can have changed.
                    journal.update(entries.map { it.copy(state = JournalState.FAILED) })
                    throw e
                }
                awaitingConsent += batchId
                TrashStart.NeedsConsent(ConsentRequest(batchId, sender, plan.fileCount, plan.totalBytes))
            }
        }
    }

    override suspend fun finishTrash(batchId: String, consentGiven: Boolean): BatchResult = locked {
        awaitingConsent -= batchId
        val pending = journal.batch(batchId).filter { it.state == JournalState.PENDING }
        if (pending.isEmpty()) return@locked BatchResult(batchId, 0, 0, 0)

        val states = gateway.trashState(pending.map { it.uri })
        val now = clock.instant()
        val notApplied = if (consentGiven) JournalState.FAILED else JournalState.CANCELLED
        val updated = pending.map { entry ->
            if (states[entry.uri] == true) {
                entry.copy(state = JournalState.APPLIED, appliedAt = now)
            } else {
                entry.copy(state = notApplied)
            }
        }
        journal.update(updated)

        val applied = updated.filter { it.state == JournalState.APPLIED }
        index.setTrashed(applied.map { it.mediaId }, trashed = true)
        BatchResult(
            batchId = batchId,
            succeeded = applied.size,
            failed = updated.count { it.state == JournalState.FAILED },
            bytes = applied.sumOf { it.sizeBytes },
        )
    }

    override suspend fun startRestore(batchId: String): ConsentRequest? = locked {
        val restorable = restorableRows(batchId)
        if (restorable.isEmpty()) return@locked null
        val sender = gateway.trashRequest(restorable.map { it.uri }, trash = false)
        awaitingConsent += batchId
        ConsentRequest(batchId, sender, restorable.size, restorable.sumOf { it.sizeBytes })
    }

    override suspend fun finishRestore(batchId: String, consentGiven: Boolean): BatchResult = locked {
        awaitingConsent -= batchId
        val restorable = restorableRows(batchId)
        if (restorable.isEmpty()) return@locked BatchResult(batchId, 0, 0, 0)

        val states = gateway.trashState(restorable.map { it.uri })
        val now = clock.instant()
        // A file still trashed simply stays restorable. A missing one is left
        // for reconcile, which knows whether the app can see every file.
        val undone = restorable
            .filter { states[it.uri] == false }
            .map { it.copy(state = JournalState.UNDONE, undoneAt = now) }
        journal.update(undone)
        index.setTrashed(undone.map { it.mediaId }, trashed = false)
        BatchResult(
            batchId = batchId,
            succeeded = undone.size,
            failed = if (consentGiven) restorable.size - undone.size else 0,
            bytes = undone.sumOf { it.sizeBytes },
        )
    }

    override suspend fun reconcile(canSeeAllMedia: Boolean): Int = locked {
        val pending = journal.inState(JournalState.PENDING).filter { it.batchId !in awaitingConsent }
        val applied = journal.inState(JournalState.APPLIED)
            .filter { it.type == ActionType.TRASH && it.batchId !in awaitingConsent }
        if (pending.isEmpty() && applied.isEmpty()) return@locked 0

        val states = gateway.trashState((pending + applied).map { it.uri })
        val now = clock.instant()
        val updates = buildList {
            pending.forEach { entry ->
                when (states[entry.uri]) {
                    // The dialog was confirmed but the app died before recording it.
                    true -> add(entry.copy(state = JournalState.APPLIED, appliedAt = now))
                    // Nothing happened: roll back by marking the request cancelled.
                    false -> add(entry.copy(state = JournalState.CANCELLED))
                    null -> if (canSeeAllMedia) add(entry.copy(state = JournalState.CANCELLED))
                }
            }
            applied.forEach { entry ->
                when (states[entry.uri]) {
                    true -> Unit
                    // Restored somewhere else, such as the Gallery app's trash.
                    false -> add(entry.copy(state = JournalState.UNDONE, undoneAt = now))
                    // Android emptied it after 30 days, or another app deleted it.
                    null -> if (canSeeAllMedia) add(entry.copy(state = JournalState.EXPIRED))
                }
            }
        }
        journal.update(updates)
        index.setTrashed(updates.filter { it.state == JournalState.APPLIED }.map { it.mediaId }, trashed = true)
        index.setTrashed(updates.filter { it.state == JournalState.UNDONE }.map { it.mediaId }, trashed = false)
        updates.size
    }

    override fun observeTrash(): Flow<List<TrashBatch>> =
        journal.observe(ActionType.TRASH, JournalState.APPLIED).map { rows ->
            rows.groupBy { it.batchId }.map { (batchId, entries) ->
                TrashBatch(
                    batchId = batchId,
                    trashedAt = entries.mapNotNull { it.appliedAt }.minOrNull() ?: entries.first().createdAt,
                    entries = entries,
                )
            }
        }

    private suspend fun restorableRows(batchId: String): List<JournalEntry> =
        journal.batch(batchId).filter { it.type == ActionType.TRASH && it.state == JournalState.APPLIED }

    private suspend fun <T> locked(block: suspend () -> T): T =
        withContext(ioDispatcher) { mutex.withLock { block() } }
}
