package app.tidyfox.actions

import app.tidyfox.core.model.ActionReason
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ActionPlanTest {

    @Test
    fun handPickedPlanMarksEveryFileAsPickedByTheUser() {
        val plan = ActionPlan.pickedByHand(listOf(media(1), media(2)))

        assertThat(plan.items.map { it.reason }.distinct()).containsExactly(ActionReason.PICKED_BY_HAND)
        assertThat(plan.items.all { it.pickedByHand }).isTrue()
    }

    @Test
    fun totalsAddUp() {
        val plan = ActionPlan.pickedByHand(listOf(media(1, sizeBytes = 300), media(2, sizeBytes = 700)))

        assertThat(plan.fileCount).isEqualTo(2)
        assertThat(plan.totalBytes).isEqualTo(1_000)
    }

    @Test
    fun onlyKeepsTheTickedFilesAndTheGroups() {
        val group = KeepGroup(setOf(1, 2))
        val plan = ActionPlan.pickedByHand(listOf(media(1), media(2), media(3))).copy(keepGroups = listOf(group))

        val ticked = plan.only(setOf(1, 3))

        assertThat(ticked.ids).containsExactly(1L, 3L).inOrder()
        assertThat(ticked.keepGroups).containsExactly(group)
    }
}
