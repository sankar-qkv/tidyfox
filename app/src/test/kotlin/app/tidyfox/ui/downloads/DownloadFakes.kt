package app.tidyfox.ui.downloads

import app.tidyfox.core.db.DocLabel
import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.LabelInput
import app.tidyfox.core.db.NotedFile
import app.tidyfox.core.db.TextIndex
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexProgress
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.notify.Notifier
import app.tidyfox.ui.docFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Noon, so the day is the same wherever the tests run. */
internal fun clockOn(day: String): Clock =
    Clock.fixed(LocalDate.parse(day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())

internal fun received(id: Long, name: String = "DOC-20261127-WA000$id.pdf", title: String? = null, folder: String = "Download"): IndexedDoc = IndexedDoc(
    docFile(id, name = name, folder = folder),
    DocText(
        pageCount = 2, ocrPages = emptyList(), title = title ?: name, titleSource = if (title == null) TitleSource.FILE_NAME else TitleSource.LARGEST_TEXT,
        charCount = 1, extractorVersion = 1, extractedAt = Instant.EPOCH, extractMillis = 1,
    ),
)

internal class FakeFileNotes(vararg files: NotedFile) : FileNotes {
    val files = MutableStateFlow(files.toList())

    operator fun get(id: Long): NotedFile = files.value.first { it.item.file.id == id }

    private fun change(id: Long, with: (NotedFile) -> NotedFile) {
        files.value = files.value.map { if (it.item.file.id == id) with(it) else it }
    }

    override fun observe() = files
    override suspend fun notice(ids: Collection<Long>, at: Instant) = ids.forEach { id -> change(id) { it.copy(noticedAt = at) } }
    override suspend fun dismissNew(id: Long) = change(id) { it.copy(noticedAt = null) }
    override suspend fun keepUntil(id: Long, day: LocalDate?) =
        change(id) { it.copy(keepUntil = day, noticedAt = null, isReminded = false, changedSinceSet = false) }

    override suspend fun markReminded(ids: Collection<Long>) = ids.forEach { id -> change(id) { it.copy(isReminded = true) } }
    override suspend fun keepName(id: Long) = change(id) { it.copy(keepsName = true) }
    override suspend fun newestFileId() = 0L
    override suspend fun filesAfter(id: Long) = emptyList<FileItem>()
}

internal class FakeNotifier(var allowed: Boolean = true) : Notifier {
    val reminders = mutableListOf<Int>()
    var cleared = 0
    override fun askAboutNew(files: List<NotedFile>) = Unit
    override fun remindDue(count: Int): Boolean {
        if (allowed) reminders += count
        return allowed
    }

    override fun clearNew() {
        cleared++
    }

    override fun clearDue() {
        cleared++
    }
}

/** Only the documents list; nothing else is used by these screens. */
internal class FakeDocuments(docs: List<IndexedDoc>) : TextIndex {
    val docs = MutableStateFlow(docs)
    override fun observeDocuments(limit: Int) = docs
    override fun observeFile(fileId: Long) = docs.map { all -> all.firstOrNull { it.file.id == fileId } }
    override suspend fun nextPending(limit: Int) = emptyList<FileItem>()
    override suspend fun claim(file: FileItem) = false
    override suspend fun giveUp(file: FileItem) = Unit
    override suspend fun requeueInterrupted() = 0
    override suspend fun nextNeedingOcr(limit: Int) = emptyList<FileItem>()
    override suspend fun needingOcrCount() = 0
    override suspend fun claimOcr(file: FileItem) = false
    override suspend fun releaseOcr(file: FileItem) = Unit
    override suspend fun giveUpOcr(file: FileItem) = Unit
    override suspend fun saveOcr(file: FileItem, doc: DocText, chunks: List<TextChunk>) = false
    override suspend fun release(file: FileItem) = Unit
    override suspend fun save(file: FileItem, doc: DocText, chunks: List<TextChunk>, status: IndexStatus) = false
    override fun observeProgress() = emptyFlow<IndexProgress>()
    override fun observeIndexed(limit: Int) = emptyFlow<List<IndexedDoc>>()
    override suspend fun doc(fileId: Long): DocText? = null
    override suspend fun chunks(fileId: Long) = emptyList<TextChunk>()
    override suspend fun requeueOutdated(version: Int) = 0
    override suspend fun requeueOutdated(version: Int, exts: Set<String>) = 0
    override suspend fun needsLabels() = false
    override suspend fun labelInputs() = emptyList<LabelInput>()
    override suspend fun saveLabels(labels: List<DocLabel>) = Unit
}
