package app.tidyfox.ui.photos

import android.app.PendingIntent
import android.content.Intent
import app.tidyfox.actions.photos.PhotoTrashExecutor
import app.tidyfox.actions.photos.PhotoPlan
import app.tidyfox.actions.photos.PhotoBatchResult
import app.tidyfox.actions.photos.ConsentRequest
import app.tidyfox.actions.photos.PhotoSafetyRules
import app.tidyfox.actions.photos.PhotoSafetyVerdict
import app.tidyfox.actions.photos.PhotoTrashBatch
import app.tidyfox.actions.photos.PhotoTrashStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.robolectric.RuntimeEnvironment

/**
 * An executor that applies the real safety rules, then succeeds or fails as
 * the test says. Needs Robolectric for the dialog's IntentSender.
 */
internal class FakePhotoTrashExecutor : PhotoTrashExecutor {
    var lastPlan: PhotoPlan? = null
    var trashSucceeds = true
    var restoreSucceeds = true
    var reconcileCalls = 0
    val trash = MutableStateFlow<List<PhotoTrashBatch>>(emptyList())

    private fun request(batchId: String, count: Int, bytes: Long) = ConsentRequest(
        batchId = batchId,
        intentSender = PendingIntent.getActivity(RuntimeEnvironment.getApplication(), 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
            .intentSender,
        fileCount = count,
        totalBytes = bytes,
    )

    override suspend fun startTrash(plan: PhotoPlan, secondConfirmationGiven: Boolean): PhotoTrashStart {
        lastPlan = plan
        return when (val verdict = PhotoSafetyRules.check(plan, secondConfirmationGiven)) {
            is PhotoSafetyVerdict.Refused -> PhotoTrashStart.Refused(verdict.violations)
            is PhotoSafetyVerdict.NeedsSecondConfirmation -> PhotoTrashStart.NeedsSecondConfirmation(verdict.fileCount, verdict.totalBytes)
            PhotoSafetyVerdict.Allowed -> PhotoTrashStart.NeedsConsent(request("batch-1", plan.fileCount, plan.totalBytes))
        }
    }

    override suspend fun finishTrash(batchId: String, consentGiven: Boolean): PhotoBatchResult {
        val plan = checkNotNull(lastPlan)
        return if (consentGiven && trashSucceeds) {
            PhotoBatchResult(batchId, plan.fileCount, 0, plan.totalBytes)
        } else {
            PhotoBatchResult(batchId, 0, if (consentGiven) plan.fileCount else 0, 0)
        }
    }

    override suspend fun startRestore(batchId: String): ConsentRequest? {
        val plan = lastPlan ?: return request(batchId, 1, 1)
        return request(batchId, plan.fileCount, plan.totalBytes)
    }

    override suspend fun finishRestore(batchId: String, consentGiven: Boolean): PhotoBatchResult {
        val count = lastPlan?.fileCount ?: 1
        val bytes = lastPlan?.totalBytes ?: 1
        return if (consentGiven && restoreSucceeds) PhotoBatchResult(batchId, count, 0, bytes) else PhotoBatchResult(batchId, 0, 0, 0)
    }

    override suspend fun reconcile(canSeeAllMedia: Boolean): Int {
        reconcileCalls++
        return 0
    }

    override fun observeTrash(): Flow<List<PhotoTrashBatch>> = trash
}
