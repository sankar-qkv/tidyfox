package app.tidyfox.actions.photos

import android.content.IntentSender
import app.tidyfox.core.model.JournalEntry
import kotlinx.coroutines.flow.Flow
import java.time.Duration
import java.time.Instant

/**
 * Android's own confirmation dialog for one batch. The screen launches
 * [intentSender] and reports the answer back to the executor.
 */
data class ConsentRequest(
    val batchId: String,
    val intentSender: IntentSender,
    val fileCount: Int,
    val totalBytes: Long,
)

sealed interface PhotoTrashStart {
    /** The plan passed every rule; ask Android's dialog next. */
    data class NeedsConsent(val request: ConsentRequest) : PhotoTrashStart

    /** The batch is very large; ask the user once more, then start again with the second confirmation. */
    data class NeedsSecondConfirmation(val fileCount: Int, val totalBytes: Long) : PhotoTrashStart

    /** The plan breaks a safety rule; nothing was journaled or requested. */
    data class Refused(val violations: List<PhotoSafetyViolation>) : PhotoTrashStart
}

/** What actually happened to a batch, checked against MediaStore rather than assumed. */
data class PhotoBatchResult(
    val batchId: String,
    /** Files trashed (or restored, for a restore). */
    val succeeded: Int,
    /** Files the user confirmed but Android did not change. */
    val failed: Int,
    /** Size of the files in [succeeded]. */
    val bytes: Long,
)

/** One batch in the Trash screen: files trashed together, restored together. */
data class PhotoTrashBatch(
    val batchId: String,
    val trashedAt: Instant,
    val entries: List<JournalEntry>,
) {
    val fileCount: Int get() = entries.size
    val totalBytes: Long get() = entries.sumOf { it.sizeBytes }

    /** Android removes trashed files for good 30 days after they were trashed. */
    val expiresAt: Instant get() = trashedAt + TRASH_RETENTION

    companion object {
        val TRASH_RETENTION: Duration = Duration.ofDays(30)
    }
}

/**
 * Applies and undoes plans. Every change is journaled before it is
 * requested and checked against MediaStore after, so a crash at any point
 * leaves a journal that [reconcile] can finish.
 */
interface PhotoTrashExecutor {

    /** Checks the safety rules and, if they pass, journals the batch and prepares Android's dialog. */
    suspend fun startTrash(plan: PhotoPlan, secondConfirmationGiven: Boolean = false): PhotoTrashStart

    /** Call with the dialog's answer. */
    suspend fun finishTrash(batchId: String, consentGiven: Boolean): PhotoBatchResult

    /** Prepares Android's dialog to put a whole batch back, or null if nothing in it can be restored. */
    suspend fun startRestore(batchId: String): ConsentRequest?

    /** Call with the dialog's answer. */
    suspend fun finishRestore(batchId: String, consentGiven: Boolean): PhotoBatchResult

    /**
     * Settles journal rows left unfinished (by a crash, or by the user
     * restoring files in another app) by checking what MediaStore says now.
     * Rows waiting on an open dialog are left alone.
     *
     * Pass [canSeeAllMedia] false under limited access: files outside the
     * user's selection are invisible then, so a missing file proves nothing
     * and those rows are left for later.
     *
     * Returns how many rows changed.
     */
    suspend fun reconcile(canSeeAllMedia: Boolean): Int

    /** Batches that can be restored, newest first; updates live. */
    fun observeTrash(): Flow<List<PhotoTrashBatch>>
}
