package app.tidyfox.core.db

import androidx.room.Room
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.FileStamp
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class RoomFileNotesTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var files: FileIndex
    private lateinit var notes: FileNotes
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val day = LocalDate.of(2027, 1, 25)

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java).allowMainThreadQueries().build()
        files = RoomFileIndex(db)
        notes = RoomFileNotes(db)
    }

    @After
    fun tearDown() = db.close()

    private fun stamp(name: String, modified: Instant = now) = FileStamp("/s/$name", name, "pdf", "Download", 100, modified)

    private suspend fun add(name: String): FileItem {
        files.applyScan(ScanChanges(added = listOf(stamp(name))))
        return checkNotNull(files.findByPath("/s/$name"))
    }

    private suspend fun only() = notes.observe().first().single()

    @Test
    fun answeringANewFileSetsItsDayAndClosesTheQuestion() = runTest {
        val a = add("a.pdf")
        notes.notice(listOf(a.id, 999), now)
        assertThat(only().noticedAt).isEqualTo(now)

        notes.keepUntil(a.id, day)

        assertThat(only().noticedAt).isNull()
        assertThat(only().keepUntil).isEqualTo(day)
        assertThat(only().isDue(day.minusDays(1))).isFalse()
        assertThat(only().isDue(day)).isTrue()
    }

    @Test
    fun wavingTheQuestionAwaySetsNoDay() = runTest {
        val a = add("a.pdf")
        notes.notice(listOf(a.id), now)
        notes.dismissNew(a.id)

        assertThat(only().noticedAt).isNull()
        assertThat(only().keepUntil).isNull()
        assertThat(only().isDue(LocalDate.MAX)).isFalse()
    }

    @Test
    fun aChangeAfterTheDayWasSetIsSeenAndANewDayStartsOver() = runTest {
        val a = add("a.pdf")
        notes.keepUntil(a.id, day)
        notes.markReminded(listOf(a.id))
        assertThat(only().changedSinceSet).isFalse()
        assertThat(only().isReminded).isTrue()

        files.applyScan(ScanChanges(changed = listOf(ScanChanges.Changed(a.id, stamp("a.pdf", now.plusSeconds(60))))))
        assertThat(only().changedSinceSet).isTrue()

        notes.keepUntil(a.id, day.plusMonths(1))
        assertThat(only().changedSinceSet).isFalse()
        assertThat(only().isReminded).isFalse()

        notes.keepUntil(a.id, null)
        assertThat(only().keepUntil).isNull()
        assertThat(only().changedSinceSet).isFalse()
    }

    @Test
    fun theDaySurvivesARenameAndTrashHidesTheFile() = runTest {
        val a = add("a.pdf")
        notes.keepUntil(a.id, day)
        files.relocate(a.id, "/s/b.pdf", "b.pdf", "Download", trashed = false, archived = false)
        assertThat(only().item.file.name).isEqualTo("b.pdf")
        assertThat(only().keepUntil).isEqualTo(day)

        files.relocate(a.id, "/t/b.pdf", "b.pdf", "t", trashed = true, archived = false)
        assertThat(notes.observe().first()).isEmpty()
    }

    @Test
    fun aNoteGoesWithItsFile() = runTest {
        val a = add("a.pdf")
        notes.keepName(a.id)
        assertThat(only().keepsName).isTrue()

        files.applyScan(ScanChanges(removedIds = listOf(a.id)))
        assertThat(notes.observe().first()).isEmpty()
    }

    @Test
    fun filesAfterReturnsOnlyLaterLiveFiles() = runTest {
        add("a.pdf")
        val last = notes.newestFileId()
        val b = add("b.pdf")

        assertThat(notes.filesAfter(last).map { it.id }).containsExactly(b.id)
    }
}
