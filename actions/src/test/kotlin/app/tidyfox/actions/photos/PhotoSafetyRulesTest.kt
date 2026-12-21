package app.tidyfox.actions.photos

import app.tidyfox.core.model.ActionReason
import app.tidyfox.core.model.photo.MediaItem
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoSafetyRulesTest {

    private fun suggested(vararg files: MediaItem) =
        PhotoPlan(files.map { PlannedPhotoTrash(it, ActionReason.PICKED_BY_HAND, pickedByHand = false) })

    private fun check(plan: PhotoPlan, second: Boolean = false) = PhotoSafetyRules.check(plan, second)

    private fun violations(plan: PhotoPlan) = (check(plan) as PhotoSafetyVerdict.Refused).violations

    @Test
    fun anOrdinaryHandPickedPlanIsAllowed() {
        assertThat(check(PhotoPlan.pickedByHand(listOf(media(1), media(2))))).isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun anEmptyPlanIsRefused() {
        assertThat(violations(PhotoPlan(emptyList()))).containsExactly(PhotoSafetyViolation.EmptyPlan)
    }

    @Test
    fun aSuggestedFavoriteIsRefused() {
        assertThat(violations(suggested(media(1), media(2, isFavorite = true))))
            .containsExactly(PhotoSafetyViolation.FavoriteNotPickedByHand(setOf(2L)))
    }

    @Test
    fun aFavoritePickedByHandIsAllowed() {
        assertThat(check(PhotoPlan.pickedByHand(listOf(media(1, isFavorite = true)))))
            .isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun aFileAlreadyInTheTrashIsRefused() {
        assertThat(violations(PhotoPlan.pickedByHand(listOf(media(1, isTrashed = true)))))
            .containsExactly(PhotoSafetyViolation.AlreadyTrashed(setOf(1L)))
    }

    @Test
    fun theSameFileTwiceIsRefused() {
        assertThat(violations(PhotoPlan.pickedByHand(listOf(media(1), media(1)))))
            .containsExactly(PhotoSafetyViolation.DuplicateEntries(setOf(1L)))
    }

    @Test
    fun removingEveryCopyInAGroupIsRefused() {
        val group = KeepGroup(setOf(1, 2))
        val plan = PhotoPlan.pickedByHand(listOf(media(1), media(2))).copy(keepGroups = listOf(group))

        assertThat(violations(plan)).containsExactly(PhotoSafetyViolation.WouldRemoveEveryCopy(group))
    }

    @Test
    fun keepingOneCopyInAGroupIsAllowed() {
        val plan = PhotoPlan.pickedByHand(listOf(media(1))).copy(keepGroups = listOf(KeepGroup(setOf(1, 2))))

        assertThat(check(plan)).isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun everyBrokenRuleIsReported() {
        val plan = suggested(media(1, isFavorite = true), media(2, isTrashed = true))

        assertThat(violations(plan)).hasSize(2)
    }

    @Test
    fun fiveHundredFilesNeedNoSecondConfirmation() {
        val plan = PhotoPlan.pickedByHand((1L..500L).map { media(it, sizeBytes = 1) })

        assertThat(check(plan)).isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun overFiveHundredFilesNeedASecondConfirmation() {
        val plan = PhotoPlan.pickedByHand((1L..501L).map { media(it, sizeBytes = 1) })

        assertThat(check(plan)).isEqualTo(PhotoSafetyVerdict.NeedsSecondConfirmation(501, 501))
        assertThat(check(plan, second = true)).isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun overFiveGigabytesNeedsASecondConfirmation() {
        val exactly = PhotoPlan.pickedByHand(listOf(media(1, sizeBytes = 5_000_000_000)))
        val over = PhotoPlan.pickedByHand(listOf(media(1, sizeBytes = 5_000_000_001)))

        assertThat(check(exactly)).isEqualTo(PhotoSafetyVerdict.Allowed)
        assertThat(check(over)).isInstanceOf(PhotoSafetyVerdict.NeedsSecondConfirmation::class.java)
        assertThat(check(over, second = true)).isEqualTo(PhotoSafetyVerdict.Allowed)
    }

    @Test
    fun aSecondConfirmationNeverOverridesARefusal() {
        assertThat(check(PhotoPlan(emptyList()), second = true)).isInstanceOf(PhotoSafetyVerdict.Refused::class.java)
    }
}
