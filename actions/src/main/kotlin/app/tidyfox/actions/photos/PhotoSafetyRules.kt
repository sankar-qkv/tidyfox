package app.tidyfox.actions.photos

import app.tidyfox.actions.BatchLimits

/** A reason a plan cannot run as it stands. */
sealed interface PhotoSafetyViolation {
    /** Nothing is selected. */
    data object EmptyPlan : PhotoSafetyViolation

    /** The same file appears more than once. */
    data class DuplicateEntries(val ids: Set<Long>) : PhotoSafetyViolation

    /** A favorite was suggested rather than picked by the user. */
    data class FavoriteNotPickedByHand(val ids: Set<Long>) : PhotoSafetyViolation

    /** The file is already in the trash. */
    data class AlreadyTrashed(val ids: Set<Long>) : PhotoSafetyViolation

    /** Every copy in a group would go; one must stay. */
    data class WouldRemoveEveryCopy(val group: KeepGroup) : PhotoSafetyViolation
}

sealed interface PhotoSafetyVerdict {
    data object Allowed : PhotoSafetyVerdict

    /** Safe, but big enough that the user must confirm a second time. */
    data class NeedsSecondConfirmation(val fileCount: Int, val totalBytes: Long) : PhotoSafetyVerdict

    data class Refused(val violations: List<PhotoSafetyViolation>) : PhotoSafetyVerdict
}

/**
 * The rules every plan passes before any file is touched. They are checked
 * here, in the only module that can change files, so no screen or analyzer
 * can skip them.
 */
object PhotoSafetyRules {

    fun check(plan: PhotoPlan, secondConfirmationGiven: Boolean): PhotoSafetyVerdict {
        val violations = buildList {
            if (plan.items.isEmpty()) add(PhotoSafetyViolation.EmptyPlan)

            val ids = plan.items.map { it.item.id }
            val repeated = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (repeated.isNotEmpty()) add(PhotoSafetyViolation.DuplicateEntries(repeated))

            val suggestedFavorites = plan.items
                .filter { it.item.isFavorite && !it.pickedByHand }
                .mapTo(LinkedHashSet()) { it.item.id }
            if (suggestedFavorites.isNotEmpty()) add(PhotoSafetyViolation.FavoriteNotPickedByHand(suggestedFavorites))

            val trashed = plan.items.filter { it.item.isTrashed }.mapTo(LinkedHashSet()) { it.item.id }
            if (trashed.isNotEmpty()) add(PhotoSafetyViolation.AlreadyTrashed(trashed))

            val planned = ids.toSet()
            plan.keepGroups
                .filter { group -> group.memberIds.isNotEmpty() && planned.containsAll(group.memberIds) }
                .forEach { add(PhotoSafetyViolation.WouldRemoveEveryCopy(it)) }
        }
        if (violations.isNotEmpty()) return PhotoSafetyVerdict.Refused(violations)

        val large = BatchLimits.needsSecondConfirmation(plan.fileCount, plan.totalBytes)
        return if (large && !secondConfirmationGiven) {
            PhotoSafetyVerdict.NeedsSecondConfirmation(plan.fileCount, plan.totalBytes)
        } else {
            PhotoSafetyVerdict.Allowed
        }
    }
}
