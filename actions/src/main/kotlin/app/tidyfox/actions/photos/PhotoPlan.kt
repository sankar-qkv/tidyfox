package app.tidyfox.actions.photos

import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.photo.MediaItem

/** One file the plan would move to trash, and why. */
data class PlannedPhotoTrash(
    val item: MediaItem,
    val reason: ActionReason,
    /** True when the user chose this file themselves rather than accepting a suggestion. */
    val pickedByHand: Boolean,
)

/**
 * Files that are copies of each other (duplicates or similar shots). However
 * a plan is edited, at least one of them must stay out of the trash.
 */
data class KeepGroup(val memberIds: Set<Long>)

/**
 * What the user is about to confirm: every file, the reason for each, and
 * the groups that must keep a copy. Plans are values; unticking a file in
 * review makes a new plan with [only].
 */
data class PhotoPlan(
    val items: List<PlannedPhotoTrash>,
    val keepGroups: List<KeepGroup> = emptyList(),
) {
    val fileCount: Int get() = items.size

    val totalBytes: Long get() = items.sumOf { it.item.sizeBytes }

    val ids: Set<Long> get() = items.mapTo(LinkedHashSet()) { it.item.id }

    /** The same plan, keeping only the files whose ids are in [ids]. */
    fun only(ids: Set<Long>): PhotoPlan = copy(items = items.filter { it.item.id in ids })

    companion object {
        /** A plan for files the user picked one by one. */
        fun pickedByHand(files: List<MediaItem>) = PhotoPlan(
            items = files.map { PlannedPhotoTrash(it, ActionReason.PICKED_BY_HAND, pickedByHand = true) },
        )
    }
}
