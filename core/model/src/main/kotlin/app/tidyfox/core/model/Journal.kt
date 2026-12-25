package app.tidyfox.core.model

import java.time.Instant

/**
 * What an action does to a file. There is deliberately no "delete": the app
 * has no way to remove a file for good. Only files in Tidyfox's own trash
 * folder are removed, 30 days after they were trashed.
 */
enum class ActionType { TRASH, ARCHIVE, RENAME, MOVE }

/** What a journal row points at: a MediaStore item (v1.1 photos) or an indexed file. */
enum class JournalTarget { MEDIA, FILE }

/** Why a file was picked. Shown next to every file before the user confirms. */
enum class ActionReason {
    /** The user chose this file themselves. */
    PICKED_BY_HAND,

    /** Another file that stays holds the same text. */
    COPY,

    /** Part of a subject whose files were all last modified over a year ago. */
    OLD_SUBJECT,

    /** What the user typed describes this file. */
    ASKED_FOR,

    /** The day the user said they might be done with it has come. */
    KEEP_DATE_PASSED,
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

    /** The trashed file was removed for good after its 30 days, or it vanished. */
    EXPIRED,
}

/**
 * One row of the action journal: one action on one file. Rows sharing a
 * [batchId] were confirmed together and are undone together.
 *
 * [displayName] and [relativePath] describe the file as it was before the
 * action, for display.
 *
 * MEDIA rows ([target]) carry [mediaId] and [uri]; Android's own trash holds
 * the file. [afterDisplayName] and [afterRelativePath] are unused for now.
 *
 * FILE rows carry [fileId] and absolute paths, written before the action runs
 * so a crash can always be settled by looking at the disk:
 * - [beforePath]: where the file was.
 * - [afterPath]: where it went: the trash folder (trash, and the originals of
 *   an archive), the new folder (move) or the new name (rename).
 * - [archivePath] and [archiveEntry]: the zip holding a copy, and its name inside it.
 * - [restoredPath]: set only when undo found [beforePath] taken and put the
 *   file beside it instead of overwriting anything.
 * - [sha256] and [dateModified]: the original bytes and modified time, so a
 *   restore can prove it is byte-identical and keep "not modified since" true.
 */
data class JournalEntry(
    val id: Long = 0,
    val batchId: String,
    val type: ActionType,
    val target: JournalTarget,
    val mediaId: Long? = null,
    val uri: String? = null,
    val fileId: Long? = null,
    val displayName: String,
    val relativePath: String,
    val afterDisplayName: String? = null,
    val afterRelativePath: String? = null,
    val beforePath: String? = null,
    val afterPath: String? = null,
    val archivePath: String? = null,
    val archiveEntry: String? = null,
    val restoredPath: String? = null,
    val sha256: String? = null,
    val dateModified: Instant? = null,
    val sizeBytes: Long,
    val reason: ActionReason,
    val state: JournalState,
    val createdAt: Instant,
    val appliedAt: Instant? = null,
    val undoneAt: Instant? = null,
)
