package app.tidyfox.actions

/** A reason a plan cannot run as it stands. */
sealed interface SafetyViolation {
    /** Nothing is selected. */
    data object EmptyPlan : SafetyViolation

    /** The same file appears more than once. */
    data class DuplicateEntries(val ids: Set<Long>) : SafetyViolation

    /** A favorite was suggested rather than picked by the user. */
    data class FavoriteNotPickedByHand(val ids: Set<Long>) : SafetyViolation

    /** The file is already in the trash. */
    data class AlreadyTrashed(val ids: Set<Long>) : SafetyViolation

    /** Every copy in a group would go; one must stay. */
    data class WouldRemoveEveryCopy(val group: KeepGroup) : SafetyViolation
}

sealed interface SafetyVerdict {
    data object Allowed : SafetyVerdict

    /** Safe, but big enough that the user must confirm a second time. */
    data class NeedsSecondConfirmation(val fileCount: Int, val totalBytes: Long) : SafetyVerdict

    data class Refused(val violations: List<SafetyViolation>) : SafetyVerdict
}

/**
 * The rules every plan passes before any file is touched. They are checked
 * here, in the only module that can change files, so no screen or analyzer
 * can skip them.
 */
object SafetyRules {

    /** Batches over this many files need a second confirmation. */
    const val SECOND_CONFIRMATION_FILES = 2_000

    /** Batches over 10 GB need a second confirmation (decimal GB, as Android shows sizes). */
    const val SECOND_CONFIRMATION_BYTES = 10_000_000_000L

    fun check(plan: ActionPlan, secondConfirmationGiven: Boolean): SafetyVerdict {
        val violations = buildList {
            if (plan.items.isEmpty()) add(SafetyViolation.EmptyPlan)

            val ids = plan.items.map { it.item.id }
            val repeated = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (repeated.isNotEmpty()) add(SafetyViolation.DuplicateEntries(repeated))

            val suggestedFavorites = plan.items
                .filter { it.item.isFavorite && !it.pickedByHand }
                .mapTo(LinkedHashSet()) { it.item.id }
            if (suggestedFavorites.isNotEmpty()) add(SafetyViolation.FavoriteNotPickedByHand(suggestedFavorites))

            val trashed = plan.items.filter { it.item.isTrashed }.mapTo(LinkedHashSet()) { it.item.id }
            if (trashed.isNotEmpty()) add(SafetyViolation.AlreadyTrashed(trashed))

            val planned = ids.toSet()
            plan.keepGroups
                .filter { group -> group.memberIds.isNotEmpty() && planned.containsAll(group.memberIds) }
                .forEach { add(SafetyViolation.WouldRemoveEveryCopy(it)) }
        }
        if (violations.isNotEmpty()) return SafetyVerdict.Refused(violations)

        val large = plan.fileCount > SECOND_CONFIRMATION_FILES || plan.totalBytes > SECOND_CONFIRMATION_BYTES
        return if (large && !secondConfirmationGiven) {
            SafetyVerdict.NeedsSecondConfirmation(plan.fileCount, plan.totalBytes)
        } else {
            SafetyVerdict.Allowed
        }
    }
}
