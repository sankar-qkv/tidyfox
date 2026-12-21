package app.tidyfox.core.db

import androidx.room.Room
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomTextIndexTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var files: FileIndex
    private lateinit var text: TextIndex

    private fun stamp(path: String, size: Long = 100, at: Instant = Instant.parse("2024-11-02T10:15:30Z")): FileStamp {
        val name = path.substringAfterLast('/')
        return FileStamp(path, name, extensionOf(name), "Docs", size, at)
    }

    private val doc = DocText(
        pageCount = 2, ocrPages = listOf(2), title = "DBMS notes", charCount = 42, extractorVersion = 1,
        extractedAt = Instant.parse("2026-12-21T10:00:00Z"), extractMillis = 120,
    )
    private val chunks = listOf(TextChunk(1, 0, "normal forms and functional dependencies", 5))

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        files = RoomFileIndex(db)
        text = RoomTextIndex(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun file(path: String): FileItem = checkNotNull(files.findByPath(path))

    @Test
    fun pendingFilesComeNewestFirstAndSkippedOnesNever() = runTest {
        files.applyScan(
            ScanChanges(
                added = listOf(
                    stamp("/s/old.pdf", at = Instant.parse("2023-01-01T00:00:00Z")),
                    stamp("/s/new.docx", at = Instant.parse("2026-01-01T00:00:00Z")),
                    stamp("/s/photo.jpg", at = Instant.parse("2026-06-01T00:00:00Z")),
                ),
            ),
        )

        assertThat(text.nextPending(10).map { it.name }).containsExactly("new.docx", "old.pdf").inOrder()
    }

    @Test
    fun aClaimedFileStaysFailedIfNothingIsSaved() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")

        assertThat(text.claim(a)).isTrue()
        assertThat(text.claim(a)).isFalse()

        assertThat(file("/s/a.pdf").indexStatus).isEqualTo(IndexStatus.FAILED)
        assertThat(text.nextPending(10)).isEmpty()
    }

    @Test
    fun aReleasedFileIsPendingAgain() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)

        text.release(a)

        assertThat(text.nextPending(10).map { it.id }).containsExactly(a.id)
    }

    @Test
    fun savingStoresTextChunksAndTheKeywordIndex() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)

        assertThat(text.save(a, doc, chunks, IndexStatus.NEEDS_OCR)).isTrue()

        assertThat(file("/s/a.pdf").indexStatus).isEqualTo(IndexStatus.NEEDS_OCR)
        assertThat(text.doc(a.id)).isEqualTo(doc)
        assertThat(text.chunks(a.id)).isEqualTo(chunks)
        val hits = db.openHelper.readableDatabase.query("SELECT rowid FROM chunk_fts WHERE chunk_fts MATCH 'functional'").use { it.count }
        assertThat(hits).isEqualTo(1)
        val progress = text.observeProgress().first()
        assertThat(progress.read).isEqualTo(1)
        assertThat(text.observeIndexed(10).first().single().doc).isEqualTo(doc)
    }

    @Test
    fun aFileChangedWhileBeingReadIsNotSavedAndGoesBackToTheQueue() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)

        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(a.id, stamp("/s/a.pdf", size = 999)))))

        assertThat(text.save(a, doc, chunks, IndexStatus.TEXT)).isFalse()
        assertThat(text.doc(a.id)).isNull()
        assertThat(text.nextPending(10).single().sizeBytes).isEqualTo(999)
    }

    @Test
    fun aChangedFileLosesItsOldText() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)
        text.save(a, doc, chunks, IndexStatus.TEXT)

        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(a.id, stamp("/s/a.pdf", size = 999)))))

        assertThat(text.doc(a.id)).isNull()
        assertThat(text.chunks(a.id)).isEmpty()
    }

    @Test
    fun readingAgainReplacesTheOldChunks() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)
        text.save(a, doc, chunks, IndexStatus.TEXT)
        db.openHelper.writableDatabase.execSQL("UPDATE file SET index_status = 'PENDING' WHERE id = ${a.id}")
        text.claim(a)

        text.save(a, doc, listOf(TextChunk(1, 0, "new", 1)), IndexStatus.TEXT)

        assertThat(text.chunks(a.id).map { it.text }).containsExactly("new")
    }
}
