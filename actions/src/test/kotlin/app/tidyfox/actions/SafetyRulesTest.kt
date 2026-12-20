package app.tidyfox.actions

import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.MediaItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SafetyRulesTest {

    private fun suggested(vararg files: MediaItem) =
        ActionPlan(files.map { PlannedTrash(it, ActionReason.PICKED_BY_HAND, pickedByHand = false) })

    private fun check(plan: ActionPlan, second: Boolean = false) = SafetyRules.check(plan, second)

    private fun violations(plan: ActionPlan) = (check(plan) as SafetyVerdict.Refused).violations

    @Test
    fun anOrdinaryHandPickedPlanIsAllowed() {
        assertThat(check(ActionPlan.pickedByHand(listOf(media(1), media(2))))).isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun anEmptyPlanIsRefused() {
        assertThat(violations(ActionPlan(emptyList()))).containsExactly(SafetyViolation.EmptyPlan)
    }

    @Test
    fun aSuggestedFavoriteIsRefused() {
        assertThat(violations(suggested(media(1), media(2, isFavorite = true))))
            .containsExactly(SafetyViolation.FavoriteNotPickedByHand(setOf(2L)))
    }

    @Test
    fun aFavoritePickedByHandIsAllowed() {
        assertThat(check(ActionPlan.pickedByHand(listOf(media(1, isFavorite = true)))))
            .isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun aFileAlreadyInTheTrashIsRefused() {
        assertThat(violations(ActionPlan.pickedByHand(listOf(media(1, isTrashed = true)))))
            .containsExactly(SafetyViolation.AlreadyTrashed(setOf(1L)))
    }

    @Test
    fun theSameFileTwiceIsRefused() {
        assertThat(violations(ActionPlan.pickedByHand(listOf(media(1), media(1)))))
            .containsExactly(SafetyViolation.DuplicateEntries(setOf(1L)))
    }

    @Test
    fun removingEveryCopyInAGroupIsRefused() {
        val group = KeepGroup(setOf(1, 2))
        val plan = ActionPlan.pickedByHand(listOf(media(1), media(2))).copy(keepGroups = listOf(group))

        assertThat(violations(plan)).containsExactly(SafetyViolation.WouldRemoveEveryCopy(group))
    }

    @Test
    fun keepingOneCopyInAGroupIsAllowed() {
        val plan = ActionPlan.pickedByHand(listOf(media(1))).copy(keepGroups = listOf(KeepGroup(setOf(1, 2))))

        assertThat(check(plan)).isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun everyBrokenRuleIsReported() {
        val plan = suggested(media(1, isFavorite = true), media(2, isTrashed = true))

        assertThat(violations(plan)).hasSize(2)
    }

    @Test
    fun twoThousandFilesNeedNoSecondConfirmation() {
        val plan = ActionPlan.pickedByHand((1L..2_000L).map { media(it, sizeBytes = 1) })

        assertThat(check(plan)).isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun overTwoThousandFilesNeedASecondConfirmation() {
        val plan = ActionPlan.pickedByHand((1L..2_001L).map { media(it, sizeBytes = 1) })

        assertThat(check(plan)).isEqualTo(SafetyVerdict.NeedsSecondConfirmation(2_001, 2_001))
        assertThat(check(plan, second = true)).isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun overTenGigabytesNeedsASecondConfirmation() {
        val exactly = ActionPlan.pickedByHand(listOf(media(1, sizeBytes = 10_000_000_000)))
        val over = ActionPlan.pickedByHand(listOf(media(1, sizeBytes = 10_000_000_001)))

        assertThat(check(exactly)).isEqualTo(SafetyVerdict.Allowed)
        assertThat(check(over)).isInstanceOf(SafetyVerdict.NeedsSecondConfirmation::class.java)
        assertThat(check(over, second = true)).isEqualTo(SafetyVerdict.Allowed)
    }

    @Test
    fun aSecondConfirmationNeverOverridesARefusal() {
        assertThat(check(ActionPlan(emptyList()), second = true)).isInstanceOf(SafetyVerdict.Refused::class.java)
    }
}
