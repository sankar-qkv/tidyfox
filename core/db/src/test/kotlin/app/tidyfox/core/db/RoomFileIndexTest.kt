package app.tidyfox.core.db

import androidx.room.Room
import app.cash.turbine.test
import app.tidyfox.core.model.file.FileKind
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.KindTotal
import app.tidyfox.core.model.file.extensionOf
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomFileIndexTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var index: FileIndex

    private val modified = Instant.parse("2024-11-02T10:15:30Z")

    private fun stamp(path: String, size: Long = 100, at: Instant = modified): FileStamp {
        val name = path.substringAfterLast('/')
        return FileStamp(path, name, extensionOf(name), path.substringBeforeLast('/').substringAfter("/0/"), size, at)
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        index = RoomFileIndex(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun idOf(path: String) = checkNotNull(index.findByPath(path)).id

    @Test
    fun addedFilesWaitForIndexingOnlyWhenTheyCanBeRead() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/Docs/a.pdf"), stamp("/s/0/DCIM/b.jpg"))))

        assertThat(index.findByPath("/s/0/Docs/a.pdf")?.indexStatus).isEqualTo(IndexStatus.PENDING)
        assertThat(index.findByPath("/s/0/DCIM/b.jpg")?.indexStatus).isEqualTo(IndexStatus.SKIPPED)
        assertThat(index.findByPath("/s/0/Docs/a.pdf")?.dateModified).isEqualTo(modified)
    }

    @Test
    fun aChangedFileGoesBackToTheQueue() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/a.pdf"))))
        val id = idOf("/s/0/a.pdf")
        db.openHelper.writableDatabase.execSQL("UPDATE file SET index_status = 'DONE', content_hash = 'x' WHERE id = $id")

        index.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(id, stamp("/s/0/a.pdf", size = 300)))))

        val file = checkNotNull(index.findByPath("/s/0/a.pdf"))
        assertThat(file.sizeBytes).isEqualTo(300)
        assertThat(file.indexStatus).isEqualTo(IndexStatus.PENDING)
        assertThat(file.contentHash).isNull()
        assertThat(file.id).isEqualTo(id)
    }

    @Test
    fun liveStampsMatchThePrefixLiterally() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/My_Notes/a.pdf"), stamp("/s/0/MyXNotes/b.pdf"))))

        assertThat(index.liveStamps("/s/0/My_Notes/").map { it.path }).containsExactly("/s/0/My_Notes/a.pdf")
    }

    @Test
    fun trashedAndArchivedFilesAreNotLive() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/a.pdf"), stamp("/s/0/b.pdf"), stamp("/s/0/c.pdf"))))
        index.relocate(idOf("/s/0/a.pdf"), "/s/0/Tidyfox/.trash/x/1/a.pdf", "a.pdf", "Tidyfox/.trash/x/1", trashed = true, archived = false)
        index.relocate(idOf("/s/0/b.pdf"), "/s/0/A.zip!/b.pdf", "b.pdf", "", trashed = false, archived = true)

        assertThat(index.liveStamps("/s/0/").map { it.path }).containsExactly("/s/0/c.pdf")
        index.observeLive().test {
            assertThat(awaitItem().map { it.name }).containsExactly("c.pdf")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun removingAFileRemovesItsTextToo() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/a.pdf"))))
        val id = idOf("/s/0/a.pdf")
        val sql = db.openHelper.writableDatabase
        sql.execSQL("INSERT INTO doc (file_id, page_count, has_text_layer, ocr_pages, char_count, extractor_version, extracted_at, extract_millis) VALUES ($id, 1, 1, '', 5, 1, 0, 0)")
        sql.execSQL("INSERT INTO chunk (file_id, page, ordinal, text, token_count) VALUES ($id, 1, 0, 'normalization in DBMS गणित', 4)")
        sql.query("SELECT COUNT(*) FROM chunk_fts WHERE chunk_fts MATCH 'गणित'").use { it.moveToFirst(); assertThat(it.getInt(0)).isEqualTo(1) }

        index.applyScan(ScanChanges(removedIds = listOf(id)))

        for (table in listOf("doc", "chunk")) {
            sql.query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); assertThat(it.getInt(0)).isEqualTo(0) }
        }
        sql.query("SELECT COUNT(*) FROM chunk_fts WHERE chunk_fts MATCH 'normalization'").use {
            it.moveToFirst(); assertThat(it.getInt(0)).isEqualTo(0)
        }
    }

    @Test
    fun totalsAreGroupedByKind() = runTest {
        index.applyScan(
            ScanChanges(
                added = listOf(
                    stamp("/s/0/a.pdf", 10), stamp("/s/0/b.PDF".lowercase(), 20), stamp("/s/0/c.pptx", 5),
                    stamp("/s/0/d.docx", 1), stamp("/s/0/e.md", 2), stamp("/s/0/f.jpg", 100),
                ),
            ),
        )

        index.observeKindTotals().test {
            assertThat(awaitItem()).containsExactly(
                KindTotal(FileKind.PDF, 2, 30),
                KindTotal(FileKind.SLIDES, 1, 5),
                KindTotal(FileKind.DOCUMENT, 2, 3),
                KindTotal(FileKind.OTHER, 1, 100),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun largestFilesComeFirst() = runTest {
        index.applyScan(ScanChanges(added = (1..25).map { stamp("/s/0/f$it.pdf", size = it * 10L) }))

        index.observeLargest(20).test {
            val largest = awaitItem()
            assertThat(largest).hasSize(20)
            assertThat(largest.first().name).isEqualTo("f25.pdf")
            assertThat(largest.last().name).isEqualTo("f6.pdf")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun relocateUpdatesNameFolderAndExtension() = runTest {
        index.applyScan(ScanChanges(added = listOf(stamp("/s/0/Docs/a.pdf"))))
        val id = idOf("/s/0/Docs/a.pdf")

        index.relocate(id, "/s/0/Sem 1/DBMS notes.txt", "DBMS notes.txt", "Sem 1", trashed = false, archived = false)

        val file = index.findAll(listOf(id)).single()
        assertThat(file.path).isEqualTo("/s/0/Sem 1/DBMS notes.txt")
        assertThat(file.ext).isEqualTo("txt")
        assertThat(file.folder).isEqualTo("Sem 1")
    }
}
