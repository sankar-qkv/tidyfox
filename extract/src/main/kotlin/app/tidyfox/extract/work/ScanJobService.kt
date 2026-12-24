package app.tidyfox.extract.work

import app.tidyfox.core.common.ChargingJobService
import app.tidyfox.extract.DocumentLabeler
import app.tidyfox.extract.ocr.OcrIndexer
import app.tidyfox.index.work.VectorScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Reads scanned pages while the phone charges, then labels the library
 * again so OCR'd files get real titles and key phrases. OCR is the heaviest
 * work Tidyfox does, so it never runs on battery. If Android stops it, a
 * half-read file does not count as a failed attempt and the next run starts
 * that file again.
 */
@AndroidEntryPoint
internal class ScanJobService : ChargingJobService() {

    @Inject lateinit var ocr: OcrIndexer
    @Inject lateinit var labeler: DocumentLabeler
    @Inject lateinit var vectorScheduler: VectorScheduler

    override suspend fun work(shouldStop: () -> Boolean) {
        ocr.readScans(shouldStop)
        if (shouldStop()) return
        vectorScheduler.prepareWhenCharging()
        labeler.labelIfNeeded(shouldStop)
    }
}
