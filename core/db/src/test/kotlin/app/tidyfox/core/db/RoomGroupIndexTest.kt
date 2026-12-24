package app.tidyfox.core.db

import androidx.room.Room
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
import app.tidyfox.core.model.file.IndexStatus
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
class RoomGroupIndexTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var files: FileIndex
    private lateinit var text: TextIndex
    private lateinit var groups: GroupIndex

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java).allowMainThreadQueries().build()
        files = RoomFileIndex(db)
        text = RoomTextIndex(db)
        groups = RoomGroupIndex(db)
    }

    @After
    fun tearDown() = db.close()

    private fun stamp(name: String, year: Int, size: Long) = FileStamp("/s/$name", name, "pdf", "Docs", size, Instant.parse("$year-01-01T00:00:00Z"))

    private suspend fun add(name: String, year: Int = 2024, size: Long = 100): FileItem {
        files.applyScan(ScanChanges(added = listOf(stamp(name, year, size))))
        val file = checkNotNull(files.findByPath("/s/$name"))
        text.claim(file)
        val doc = DocText(
            pageCount = 2, ocrPages = emptyList(), title = name, charCount = 3,
            extractorVersion = 1, extractedAt = Instant.EPOCH, extractMillis = 1,
        )
        text.save(file, doc, listOf(TextChunk(1, 0, "abc", 1)), IndexStatus.TEXT)
        return file
    }

    private suspend fun trash(file: FileItem) = files.relocate(file.id, "/t/${file.name}", file.name, "t", trashed = true, archived = false)

    private suspend fun saveSubjects(vararg subjects: NewSubject) = groups.save(subjects.toList(), emptyList(), emptyList(), emptyMap())

    @Test
    fun aSubjectShowsItsLiveFilesDatesAndSize() = runTest {
        val a = add("a.pdf", 2023, 100)
        val b = add("b.pdf", 2024, 50)
        val c = add("c.pdf", 2025, 25)
        saveSubjects(NewSubject(null, "SQL", listOf(a.id, b.id, c.id)))
        trash(c)

        val subject = groups.observeSubjects().first().single()

        assertThat(subject.name).isEqualTo("SQL")
        assertThat(subject.fileCount).isEqualTo(2)
        assertThat(subject.totalBytes).isEqualTo(150)
        assertThat(subject.oldest).isEqualTo(a.dateModified)
        assertThat(subject.newest).isEqualTo(b.dateModified)
        assertThat(groups.observeSubject(subject.id).first()!!.files.map { it.file.id }).containsExactly(b.id, a.id).inOrder()
    }

    @Test
    fun aNameTheUserGaveSurvivesRegrouping() = runTest {
        val a = add("a.pdf")
        val b = add("b.pdf")
        saveSubjects(NewSubject(null, "SQL", listOf(a.id)))
        val id = groups.observeSubjects().first().single().id
        groups.rename(id, " DBMS ")
        saveSubjects(NewSubject(id, "SQL · Keys", listOf(a.id, b.id)))

        val subject = groups.observeSubjects().first().single()
        assertThat(subject.id).isEqualTo(id)
        assertThat(subject.name).isEqualTo("DBMS")
        assertThat(subject.fileCount).isEqualTo(2)
        assertThat(groups.savedSubjects().single()).isEqualTo(SavedSubject(id, "SQL · Keys", true, setOf(a.id, b.id)))

        groups.rename(id, "")
        assertThat(groups.observeSubjects().first().single().name).isEqualTo("SQL · Keys")
    }

    @Test
    fun aFilePutBackFromTheTrashIsStillInItsSubject() = runTest {
        val a = add("a.pdf")
        val b = add("b.pdf")
        saveSubjects(NewSubject(null, "SQL", listOf(a.id, b.id)))
        val id = groups.observeSubjects().first().single().id
        trash(b)
        saveSubjects(NewSubject(id, "SQL", listOf(a.id)))
        files.relocate(b.id, b.path, b.name, b.folder, trashed = false, archived = false)

        assertThat(groups.observeSubjects().first().single().fileCount).isEqualTo(2)
    }

    @Test
    fun copySetsDisappearWhenTheKeptFileGoesOrAnyFileChanges() = runTest {
        val keep = add("keep.pdf")
        val copy = add("copy.pdf")
        val sets = listOf(NewCopySet(keep.id, listOf(NewCopy(copy.id, CopyMatch.PART_OF_KEPT, 7))))
        groups.save(emptyList(), sets, listOf(listOf(keep.id, copy.id)), emptyMap())

        val set = groups.observeCopySets().first().single()
        assertThat(set.keep.file.id).isEqualTo(keep.id)
        assertThat(set.copies.map { Triple(it.doc.file.id, it.match, it.extraWords) }).containsExactly(Triple(copy.id, CopyMatch.PART_OF_KEPT, 7))
        assertThat(groups.observeSimilarSets().first()).hasSize(1)

        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(copy.id, stamp("copy.pdf", 2025, 101)))))
        assertThat(groups.observeCopySets().first()).isEmpty()
        assertThat(groups.observeSimilarSets().first()).isEmpty()

        groups.save(emptyList(), sets, emptyList(), emptyMap())
        trash(keep)
        assertThat(groups.observeCopySets().first()).isEmpty()
    }

    @Test
    fun onlyFilesOfEqualSizeAreHashedAndAChangedFileIsNot() = runTest {
        val a = add("a.pdf", size = 500)
        val b = add("b.pdf", size = 500)
        add("c.pdf", size = 501)
        val gameSave = FileStamp("/s/a.sav", "a.sav", "sav", "Game", 500, Instant.EPOCH)
        files.applyScan(ScanChanges(added = listOf(gameSave)))
        assertThat(groups.unhashedSizeTwins().map { it.id }).containsExactly(a.id, b.id)

        groups.saveContentHash(a, "h")
        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(b.id, stamp("b.pdf", 2025, 500)))))
        groups.saveContentHash(b, "h")

        val inputs = groups.inputs()
        assertThat(inputs.associate { it.fileId to it.contentHash }).containsAtLeast(a.id, "h", b.id, null)
        assertThat(inputs.map { it.name }).doesNotContain("a.sav")
    }

    @Test
    fun theStampFollowsTheLibraryAndVectorsRoundTrip() = runTest {
        val a = add("a.pdf")
        val before = groups.libraryStamp()
        groups.save(emptyList(), emptyList(), emptyList(), mapOf(a.id to floatArrayOf(0.5f, -1f), 999L to floatArrayOf(1f)))
        assertThat(groups.libraryStamp()).isEqualTo(before)
        assertThat(groups.vectors().mapValues { it.value.toList() }).containsExactly(a.id, listOf(0.5f, -1f))

        files.applyScan(ScanChanges(added = listOf(FileStamp("/s/a.jpg", "a.jpg", "jpg", "Photos", 9, Instant.EPOCH))))
        assertThat(groups.libraryStamp()).isEqualTo(before)
        add("b.pdf")
        assertThat(groups.libraryStamp()).isNotEqualTo(before)
    }
}
