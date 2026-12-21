package app.tidyfox.actions

import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.JournalEntry
import kotlinx.coroutines.flow.Flow
import java.time.Duration
import java.time.Instant

/** How long a trashed file stays recoverable before the purge removes it. */
val TRASH_RETENTION: Duration = Duration.ofDays(30)

/** What happened when a plan was handed over. */
sealed interface ActionOutcome {
    data class Refused(val violations: List<FileSafetyViolation>) : ActionOutcome

    /** Over [BatchLimits]; ask again, then call with secondConfirmationGiven. */
    data class NeedsSecondConfirmation(val fileCount: Int, val totalBytes: Long) : ActionOutcome

    data class Done(val result: FileBatchResult) : ActionOutcome
}

/** The outcome of one batch or of its undo, counted by file. */
data class FileBatchResult(
    val batchId: String,
    val type: ActionType,
    val succeeded: Int,
    val failed: Int,
    val bytes: Long,
)

/** One applied batch, as the Trash and archive screen lists it. */
data class FileBatch(
    val batchId: String,
    val type: ActionType,
    val appliedAt: Instant,
    val entries: List<JournalEntry>,
) {
    val fileCount: Int get() = entries.size
    val totalBytes: Long get() = entries.sumOf { it.sizeBytes }

    /** When the trashed files (for an archive, the trashed originals) are removed for good. */
    val purgedAt: Instant get() = appliedAt.plus(TRASH_RETENTION)
}

/**
 * Carries out document plans. The only code in the app that moves, renames,
 * archives or trashes a file. Every change is journaled before and after it
 * runs, and every batch can be undone.
 */
interface FileActionExecutor {

    /** Checks [plan] against [FileSafetyRules] and, if it passes, carries it out. */
    suspend fun execute(plan: FilePlan, secondConfirmationGiven: Boolean): ActionOutcome

    /** Reverses every applied row of a batch. Never overwrites: a taken path gets a " (1)" name beside it. */
    suspend fun undo(batchId: String): FileBatchResult

    /** Settles rows left pending by a crash, from what is on disk. Run at every app start. */
    suspend fun reconcile()

    /** Removes trash older than [TRASH_RETENTION]. Returns how many files it removed. */
    suspend fun purgeExpired(): Int

    /** Applied batches, newest first; updates live. */
    fun observeBatches(): Flow<List<FileBatch>>
}
