package app.tidyfox.actions

import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.ActionType
import app.tidyfox.core.model.file.FileItem

/** What a plan does to every file in it. */
sealed interface FileOperation {
    val type: ActionType

    /** Into Tidyfox's trash folder for 30 days. */
    data object Trash : FileOperation {
        override val type = ActionType.TRASH
    }

    /**
     * Into one zip at [zipPath] (absolute, ending in .zip). The originals go to
     * the trash only after the zip is verified, so for 30 days there are two copies.
     */
    data class Archive(val zipPath: String) : FileOperation {
        override val type = ActionType.ARCHIVE
    }

    /** Into the folder [toFolder] (absolute), on the same storage volume, under the name in [newNames] if it has one there. */
    data class Move(val toFolder: String, val newNames: Map<Long, String> = emptyMap()) : FileOperation {
        override val type = ActionType.MOVE

        internal fun nameOf(file: FileItem): String = newNames[file.id] ?: file.name
    }

    /** Each file gets the name in [newNames] (by file id), in the folder it is in. */
    data class Rename(val newNames: Map<Long, String>) : FileOperation {
        override val type = ActionType.RENAME
    }
}

/** One file in a plan, and why it is there. */
data class PlannedFile(
    val file: FileItem,
    val reason: ActionReason,
    /** True when the user chose this file themselves rather than accepting a suggestion. */
    val pickedByHand: Boolean,
)

/**
 * Files that are copies of each other (near-duplicates). However a plan is
 * edited, a trash or archive plan must leave at least one of them in place.
 */
data class FileKeepGroup(val memberIds: Set<Long>)

/**
 * What the user is about to confirm: one operation, every file with its
 * reason, and the groups that must keep a copy. Plans are values; unticking a
 * file in review makes a new plan with [only].
 */
data class FilePlan(
    val operation: FileOperation,
    val items: List<PlannedFile>,
    val keepGroups: List<FileKeepGroup> = emptyList(),
    /** What the files have in common, such as a subject's name; review suggests it for the zip. */
    val title: String? = null,
    /** What the user asked for in words, which review then starts on; null lets review suggest. */
    val asked: ActionType? = null,
) {
    val fileCount: Int get() = items.size

    val totalBytes: Long get() = items.sumOf { it.file.sizeBytes }

    val ids: Set<Long> get() = items.mapTo(LinkedHashSet()) { it.file.id }

    /** Trash and archive take files away from where the user keeps them; move and rename do not. */
    val removesFiles: Boolean get() = operation is FileOperation.Trash || operation is FileOperation.Archive

    /** The same plan, keeping only the files whose ids are in [ids]. */
    fun only(ids: Set<Long>): FilePlan = copy(items = items.filter { it.file.id in ids })

    companion object {
        /** A plan for files the user picked one by one. */
        fun pickedByHand(operation: FileOperation, files: List<FileItem>) = FilePlan(
            operation = operation,
            items = files.map { PlannedFile(it, ActionReason.PICKED_BY_HAND, pickedByHand = true) },
        )
    }
}
