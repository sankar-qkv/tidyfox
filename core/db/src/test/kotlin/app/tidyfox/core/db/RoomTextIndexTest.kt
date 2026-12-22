package app.tidyfox.core.db

import androidx.room.Room
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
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
        pageCount = 2, ocrPages = listOf(2), title = "DBMS notes", titleSource = TitleSource.METADATA,
        titleCandidates = listOf(
            TitleCandidate("DBMS notes", TitleSource.METADATA),
            TitleCandidate("Unit 2: Normal forms", TitleSource.LARGEST_TEXT),
        ),
        charCount = 42, extractorVersion = 1,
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
    fun aReadCutShortIsRetriedButAFileThatKeepsKillingTheAppIsNot() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")

        repeat(TextIndex.MAX_READ_ATTEMPTS - 1) {
            assertThat(text.claim(file("/s/a.pdf"))).isTrue()
            // The app dies here; the next run finds the file FAILED with tries left.
            assertThat(text.requeueInterrupted()).isEqualTo(1)
        }
        assertThat(text.claim(file("/s/a.pdf"))).isTrue()

        assertThat(text.requeueInterrupted()).isEqualTo(0)
        assertThat(file("/s/a.pdf").indexStatus).isEqualTo(IndexStatus.FAILED)
        assertThat(a.id).isEqualTo(file("/s/a.pdf").id)
    }

    @Test
    fun aFileTheReaderRejectedIsNotRetried() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)

        text.giveUp(a)

        assertThat(text.requeueInterrupted()).isEqualTo(0)
    }

    @Test
    fun aSavedFileStartsItsCountAgain() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        repeat(TextIndex.MAX_READ_ATTEMPTS - 1) {
            text.claim(file("/s/a.pdf"))
            text.requeueInterrupted()
        }
        val a = file("/s/a.pdf")
        text.claim(a)
        text.save(a, doc, chunks, IndexStatus.TEXT)

        // A later change sends it back; it gets every try again.
        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(a.id, stamp("/s/a.pdf", size = 200)))))
        repeat(TextIndex.MAX_READ_ATTEMPTS - 1) {
            text.claim(file("/s/a.pdf"))
            assertThat(text.requeueInterrupted()).isEqualTo(1)
        }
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
    fun beingStoppedAgainAndAgainNeverGivesUpOnAFile() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/big.pdf"))))

        // Android pausing the job (a hot phone) many times over is not the file's fault.
        repeat(TextIndex.MAX_READ_ATTEMPTS * 3) {
            val big = file("/s/big.pdf")
            assertThat(text.claim(big)).isTrue()
            text.release(big)
        }

        assertThat(text.nextPending(10).map { it.name }).containsExactly("big.pdf")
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

    private suspend fun saved(path: String, at: Instant = Instant.parse("2024-11-02T10:15:30Z")): FileItem {
        files.applyScan(ScanChanges(added = listOf(stamp(path, at = at))))
        val f = file(path)
        text.claim(f)
        text.save(f, doc, chunks, IndexStatus.TEXT)
        return file(path)
    }

    @Test
    fun titleCandidatesSurviveTheRoundTripWithTabsFlattened() = runTest {
        files.applyScan(ScanChanges(added = listOf(stamp("/s/a.pdf"))))
        val a = file("/s/a.pdf")
        text.claim(a)
        val messy = doc.titleCandidates.map { it.copy(text = it.text.replace(": ", ":\t\n")) }
        text.save(a, doc.copy(titleCandidates = messy), chunks, IndexStatus.TEXT)

        assertThat(text.doc(a.id)!!.titleCandidates).containsExactly(
            TitleCandidate("DBMS notes", TitleSource.METADATA),
            TitleCandidate("Unit 2: Normal forms", TitleSource.LARGEST_TEXT),
        ).inOrder()
    }

    @Test
    fun labelsAreSavedAndANewlyReadFileNeedsThemAgain() = runTest {
        val a = saved("/s/a.pdf")
        assertThat(text.needsLabels()).isTrue()

        text.saveLabels(listOf(DocLabel(a.id, "Normal forms", TitleSource.LARGEST_TEXT, listOf("functional dependency", "BCNF"))))

        assertThat(text.needsLabels()).isFalse()
        with(text.doc(a.id)!!) {
            assertThat(title).isEqualTo("Normal forms")
            assertThat(titleSource).isEqualTo(TitleSource.LARGEST_TEXT)
            assertThat(keyPhrases).containsExactly("functional dependency", "BCNF").inOrder()
        }
        assertThat(text.labelInputs().single()).isEqualTo(LabelInput(a.id, "a.pdf", 2, 42, doc.titleCandidates))

        db.openHelper.writableDatabase.execSQL("UPDATE file SET index_status = 'PENDING' WHERE id = ${a.id}")
        text.claim(a)
        text.save(a, doc, chunks, IndexStatus.TEXT)

        assertThat(text.needsLabels()).isTrue()
    }

    @Test
    fun anEmptyPhraseListStillCountsAsLabelled() = runTest {
        val a = saved("/s/a.pdf")

        text.saveLabels(listOf(DocLabel(a.id, "a", TitleSource.FILE_NAME, emptyList())))

        assertThat(text.needsLabels()).isFalse()
        assertThat(text.doc(a.id)!!.keyPhrases).isEmpty()
    }

    @Test
    fun filesReadByAnOlderExtractorGoBackToTheQueue() = runTest {
        val a = saved("/s/a.pdf")

        assertThat(text.requeueOutdated(version = 1)).isEqualTo(0)
        assertThat(text.requeueOutdated(version = 2)).isEqualTo(1)

        assertThat(file("/s/a.pdf").indexStatus).isEqualTo(IndexStatus.PENDING)
        // The old text stays on the card until the new one replaces it.
        assertThat(text.doc(a.id)).isNotNull()
    }

    @Test
    fun onlyTheGivenTypesGoBackToTheQueue() = runTest {
        saved("/s/a.pdf")
        val deck = saved("/s/b.pptx")

        assertThat(text.requeueOutdated(version = 2, exts = setOf("pptx", "docx"))).isEqualTo(1)

        assertThat(text.nextPending(10).map { it.id }).containsExactly(deck.id)
    }

    @Test
    fun aFileThatFailedForGoodStaysFailedWhenTheExtractorChanges() = runTest {
        val a = saved("/s/a.pdf")
        text.requeueOutdated(version = 2)
        text.claim(file("/s/a.pdf"))
        text.giveUp(file("/s/a.pdf"))

        assertThat(text.requeueOutdated(version = 3)).isEqualTo(0)
        assertThat(text.requeueInterrupted()).isEqualTo(0)
        assertThat(text.nextPending(10)).isEmpty()
        assertThat(file("/s/a.pdf").indexStatus).isEqualTo(IndexStatus.FAILED)
        assertThat(text.doc(a.id)).isNotNull()
    }

    @Test
    fun documentsAreFilesWithTextNewestFirst() = runTest {
        val old = saved("/s/old.pdf", at = Instant.parse("2023-01-01T00:00:00Z"))
        val new = saved("/s/new.pdf", at = Instant.parse("2026-01-01T00:00:00Z"))
        files.applyScan(ScanChanges(added = listOf(stamp("/s/waiting.pdf"))))

        val documents = text.observeDocuments(10).first()

        assertThat(documents.map { it.file.id }).containsExactly(new.id, old.id).inOrder()
        assertThat(text.observeFile(old.id).first()!!.doc!!.title).isEqualTo("DBMS notes")
        assertThat(text.observeFile(file("/s/waiting.pdf").id).first()!!.doc).isNull()
        assertThat(text.observeFile(9_999).first()).isNull()
    }
}
