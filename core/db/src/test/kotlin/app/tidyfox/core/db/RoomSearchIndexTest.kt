package app.tidyfox.core.db

import androidx.room.Room
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomSearchIndexTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var files: FileIndex
    private lateinit var text: TextIndex
    private lateinit var search: SearchIndex

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java).allowMainThreadQueries().build()
        files = RoomFileIndex(db)
        text = RoomTextIndex(db)
        search = RoomSearchIndex(db)
    }

    @After
    fun tearDown() = db.close()

    private suspend fun add(name: String, year: Int, vararg pages: String): FileItem {
        val path = "/s/$name"
        files.applyScan(ScanChanges(added = listOf(FileStamp(path, name, "pdf", "Docs", 100, Instant.parse("$year-01-01T00:00:00Z")))))
        val file = checkNotNull(files.findByPath(path))
        save(file, *pages)
        return file
    }

    private suspend fun save(file: FileItem, vararg pages: String) {
        text.claim(file)
        val doc = DocText(
            pageCount = pages.size, ocrPages = emptyList(), title = file.name, titleSource = TitleSource.METADATA,
            charCount = pages.sumOf { it.length }, extractorVersion = 1, extractedAt = Instant.EPOCH, extractMillis = 1,
        )
        assertThat(text.save(file, doc, pages.mapIndexed { i, page -> TextChunk(i + 1, i, page, 3) }, IndexStatus.TEXT)).isTrue()
    }

    private suspend fun embed(file: FileItem, limit: Int = 100) =
        search.saveVectors(search.chunksWithoutVectors(file.id, limit).map { ChunkVector(it.id, it.fileId, byteArrayOf(1, 2), 0.5f) })

    @Test
    fun matchesCarryTheCountsNeededToRankThem() = runTest {
        val a = add("a.pdf", 2024, "normal forms and more normal forms", "indexes")
        add("b.pdf", 2023, "cooking rice")

        val match = search.keywordMatches("\"normal\" OR \"cook*\"").single { it.fileId == a.id }

        val info = ByteBuffer.wrap(match.matchInfo).order(ByteOrder.nativeOrder()).asIntBuffer()
        // Phrases, columns, rows; then the length of this chunk; then "normal": 2 hits here, 2 in all, in 1 row.
        assertThat(listOf(info[0], info[1], info[2])).containsExactly(2, 1, 3).inOrder()
        assertThat(info[4]).isEqualTo(6)
        assertThat(listOf(info[5], info[6], info[7])).containsExactly(2, 2, 1).inOrder()
        assertThat(search.keywordMatches("\"cook*\"")).hasSize(1)
    }

    @Test
    fun filesComeNewestFirstUntilEveryChunkHasAVector() = runTest {
        val old = add("old.pdf", 2020, "one")
        val new = add("new.pdf", 2025, "two", "three")

        assertThat(search.nextFileWithoutVectors()).isEqualTo(new.id)
        embed(new, limit = 1)
        assertThat(search.nextFileWithoutVectors()).isEqualTo(new.id)
        embed(new)
        assertThat(search.nextFileWithoutVectors()).isEqualTo(old.id)
        assertThat(search.observeVectorProgress().first()).isEqualTo(VectorProgress(2, 3))
        embed(old)
        assertThat(search.nextFileWithoutVectors()).isNull()
        assertThat(search.observeVectorProgress().first().isComplete).isTrue()
        assertThat(search.vectors(0, 2)).hasSize(2)
        assertThat(search.vectorStamp().count).isEqualTo(3)
    }

    @Test
    fun aCopyReusesVectorsOnlyWhereTheTextIsTheSame() = runTest {
        val original = add("a.pdf", 2024, "same page", "page two")
        val copy = add("a (1).pdf", 2023, "same page", "page 2!!")
        embed(original)

        assertThat(search.copyVectorsFromCopies(copy.id)).isEqualTo(1)
        assertThat(search.chunksWithoutVectors(copy.id, 10).map { it.text }).containsExactly("page 2!!")
    }

    @Test
    fun readingAFileAgainDropsItsVectorsAndLateOnesAreIgnored() = runTest {
        val a = add("a.pdf", 2024, "first version")
        val late = search.chunksWithoutVectors(a.id, 10).single()
        embed(a)

        text.requeueOutdated(2)
        save(checkNotNull(files.findByPath("/s/a.pdf")), "second version")

        assertThat(search.vectorStamp().count).isEqualTo(0)
        assertThat(search.nextFileWithoutVectors()).isEqualTo(a.id)
        if (search.chunksWithoutVectors(a.id, 10).none { it.id == late.id }) {
            search.saveVectors(listOf(ChunkVector(late.id, a.id, byteArrayOf(1), 1f)))
            assertThat(search.vectorStamp().count).isEqualTo(0)
        }
    }

    @Test
    fun trashedFilesAreNotFound() = runTest {
        val a = add("a.pdf", 2024, "normal forms")
        files.relocate(a.id, "/s/.trash/a.pdf", "a.pdf", "Docs", trashed = true, archived = false)

        assertThat(search.keywordMatches("\"normal\"")).isEmpty()
        assertThat(search.nextFileWithoutVectors()).isNull()
    }
}
