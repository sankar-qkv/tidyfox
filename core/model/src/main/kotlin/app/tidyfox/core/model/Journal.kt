package app.tidyfox.core.model

import java.time.Instant

/**
 * What an action does to a file. There is deliberately no "delete": the app
 * has no way to remove a file for good. Rename and move arrive in Phase 9.
 */
enum class ActionType { TRASH, RENAME, MOVE }

/** Why a file was picked. Shown next to every file before the user confirms. */
enum class ActionReason {
    /** The user chose this file themselves. */
    PICKED_BY_HAND,
}

/** Where one journaled action stands. */
enum class JournalState {
    /** Written before Android's confirmation dialog opens; not applied yet. */
    PENDING,

    /** The change happened; it can be undone. */
    APPLIED,

    /** The user confirmed, but Android did not apply the change to this file. */
    FAILED,

    /** The user said no in Android's dialog, so nothing changed. */
    CANCELLED,

    /** The change was reversed; the file is back as it was. */
    UNDONE,

    /** Android removed the trashed file for good after its 30 days, or it vanished. */
    EXPIRED,
}

/**
 * One row of the action journal: one action on one file. Rows sharing a
 * [batchId] were confirmed together and are undone together.
 *
 * [displayName] and [relativePath] record the file as it was before the
 * action, so any batch can be put back. [afterDisplayName] and
 * [afterRelativePath] are set for renames and moves only.
 */
data class JournalEntry(
    val id: Long = 0,
    val batchId: String,
    val type: ActionType,
    val mediaId: Long,
    val uri: String,
    val displayName: String,
    val relativePath: String,
    val afterDisplayName: String? = null,
    val afterRelativePath: String? = null,
    val sizeBytes: Long,
    val reason: ActionReason,
    val state: JournalState,
    val createdAt: Instant,
    val appliedAt: Instant? = null,
    val undoneAt: Instant? = null,
)
