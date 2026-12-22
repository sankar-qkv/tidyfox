package app.tidyfox.extract.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.tidyfox.extract.DocumentLabeler
import app.tidyfox.extract.ocr.OcrIndexer
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Reads scanned pages while the phone charges, then labels the library
 * again so OCR'd files get real titles and key phrases. OCR is the heaviest
 * work Tidyfox does, so it never runs on battery. If Android stops it, a
 * half-read file does not count as a failed attempt and the next run starts
 * that file again.
 */
@HiltWorker
internal class OcrWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val ocr: OcrIndexer,
    private val labeler: DocumentLabeler,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        ocr.readScans(shouldStop = { isStopped })
        if (!isStopped) labeler.labelIfNeeded(shouldStop = { isStopped })
        return Result.success()
    }
}
