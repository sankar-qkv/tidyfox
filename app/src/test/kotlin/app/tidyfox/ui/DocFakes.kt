package app.tidyfox.ui

import app.tidyfox.actions.ActionOutcome
import app.tidyfox.actions.FileActionExecutor
import app.tidyfox.actions.FileBatch
import app.tidyfox.actions.FileBatchResult
import app.tidyfox.actions.FilePlan
import app.tidyfox.core.common.StorageRoots
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.IndexedStamp
import app.tidyfox.core.db.ScanChanges
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.PickedFolder
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.scanner.access.FileAccessChecker
import app.tidyfox.scanner.work.FileScanScheduler
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

internal fun docFile(id: Long, size: Long = 100, name: String = "notes$id.pdf", folder: String = "Documents") = FileItem(
    id = id,
    path = "/storage/emulated/0/$folder/$name",
    name = name,
    ext = extensionOf(name),
    folder = folder,
    sizeBytes = size,
    dateModified = Instant.parse("2024-11-02T10:15:30Z"),
    indexStatus = IndexStatus.PENDING,
)

internal class FakeFileActionExecutor : FileActionExecutor {
    var lastPlan: FilePlan? = null
    var lastSecondConfirmation = false
    var nextOutcome: ((FilePlan) -> ActionOutcome)? = null
    val undone = mutableListOf<String>()
    val batches = MutableStateFlow<List<FileBatch>>(emptyList())
    var reconciled = 0

    override suspend fun execute(plan: FilePlan, secondConfirmationGiven: Boolean): ActionOutcome {
        lastPlan = plan
        lastSecondConfirmation = secondConfirmationGiven
        return nextOutcome?.invoke(plan)
            ?: ActionOutcome.Done(FileBatchResult("batch-1", plan.operation.type, plan.fileCount, 0, plan.totalBytes))
    }

    override suspend fun undo(batchId: String): FileBatchResult {
        undone += batchId
        return FileBatchResult(batchId, app.tidyfox.core.model.ActionType.TRASH, 2, 0, 300)
    }

    override suspend fun reconcile() {
        reconciled++
    }

    override suspend fun purgeExpired() = 0
    override fun observeBatches(): Flow<List<FileBatch>> = batches
}

internal class FakeFileScanScheduler : FileScanScheduler {
    var scans = 0
    var dailyScheduled = 0
    override val isScanning = MutableStateFlow(false)
    override val lastScan = MutableStateFlow<FileScanResult?>(null)
    override fun scanNow() {
        scans++
    }

    override fun scheduleDaily() {
        dailyScheduled++
    }
}

internal class FakeFileAccess(var access: FileAccess) : FileAccessChecker {
    val added = mutableListOf<String>()
    override fun current() = access
    override fun pickedFolders() = added.map { PickedFolder(it, it, it.substringAfterLast('/')) }
    override fun addPickedFolder(treeUri: String) {
        added += treeUri
        access = FileAccess.PICKED_FOLDERS
    }

    override fun removePickedFolder(treeUri: String) {
        added -= treeUri
    }
}

internal class FakeStorageRoots(private val volumes: List<File>) : StorageRoots {
    override fun volumes() = volumes
}

internal class FakeFileIndex(files: List<FileItem> = emptyList()) : FileIndex {
    val files = MutableStateFlow(files)
    override suspend fun liveStamps(prefix: String) = emptyList<IndexedStamp>()
    override suspend fun applyScan(changes: ScanChanges) = Unit
    override suspend fun findAll(ids: Collection<Long>) = files.value.filter { it.id in ids }
    override suspend fun findByPath(path: String) = files.value.firstOrNull { it.path == path }
    override suspend fun relocate(id: Long, path: String, name: String, folder: String, trashed: Boolean, archived: Boolean) = Unit
    override fun observeKindTotals() = files.map { all -> all.groupBy { FileKind.of(it.ext) }.map { (k, v) -> KindTotal(k, v.size, v.sumOf { it.sizeBytes }) } }
    override fun observeLargest(limit: Int) = files.map { it.sortedByDescending { f -> f.sizeBytes }.take(limit) }
    override fun observeLive() = files
}
