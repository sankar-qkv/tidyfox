package app.tidyfox.ui

import android.app.PendingIntent
import android.content.Intent
import app.tidyfox.actions.ActionExecutor
import app.tidyfox.actions.ActionPlan
import app.tidyfox.actions.BatchResult
import app.tidyfox.actions.ConsentRequest
import app.tidyfox.actions.SafetyRules
import app.tidyfox.actions.SafetyVerdict
import app.tidyfox.actions.TrashBatch
import app.tidyfox.actions.TrashStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.RuntimeEnvironment

/**
 * An executor that applies the real safety rules, then succeeds or fails as
 * the test says. Needs Robolectric for the dialog's IntentSender.
 */
internal class FakeActionExecutor : ActionExecutor {
    var lastPlan: ActionPlan? = null
    var trashSucceeds = true
    var restoreSucceeds = true
    var reconcileCalls = 0
    val trash = MutableStateFlow<List<TrashBatch>>(emptyList())

    private fun request(batchId: String, count: Int, bytes: Long) = ConsentRequest(
        batchId = batchId,
        intentSender = PendingIntent.getActivity(RuntimeEnvironment.getApplication(), 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
            .intentSender,
        fileCount = count,
        totalBytes = bytes,
    )

    override suspend fun startTrash(plan: ActionPlan, secondConfirmationGiven: Boolean): TrashStart {
        lastPlan = plan
        return when (val verdict = SafetyRules.check(plan, secondConfirmationGiven)) {
            is SafetyVerdict.Refused -> TrashStart.Refused(verdict.violations)
            is SafetyVerdict.NeedsSecondConfirmation -> TrashStart.NeedsSecondConfirmation(verdict.fileCount, verdict.totalBytes)
            SafetyVerdict.Allowed -> TrashStart.NeedsConsent(request("batch-1", plan.fileCount, plan.totalBytes))
        }
    }

    override suspend fun finishTrash(batchId: String, consentGiven: Boolean): BatchResult {
        val plan = checkNotNull(lastPlan)
        return if (consentGiven && trashSucceeds) {
            BatchResult(batchId, plan.fileCount, 0, plan.totalBytes)
        } else {
            BatchResult(batchId, 0, if (consentGiven) plan.fileCount else 0, 0)
        }
    }

    override suspend fun startRestore(batchId: String): ConsentRequest? {
        val plan = lastPlan ?: return request(batchId, 1, 1)
        return request(batchId, plan.fileCount, plan.totalBytes)
    }

    override suspend fun finishRestore(batchId: String, consentGiven: Boolean): BatchResult {
        val count = lastPlan?.fileCount ?: 1
        val bytes = lastPlan?.totalBytes ?: 1
        return if (consentGiven && restoreSucceeds) BatchResult(batchId, count, 0, bytes) else BatchResult(batchId, 0, 0, 0)
    }

    override suspend fun reconcile(canSeeAllMedia: Boolean): Int {
        reconcileCalls++
        return 0
    }

    override fun observeTrash(): Flow<List<TrashBatch>> = trash
}
