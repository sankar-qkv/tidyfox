package app.tidyfox.extract

import app.tidyfox.core.db.FileNotes
import app.tidyfox.core.db.NotedFile
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.extract.downloads.NewDownloads
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class NewDownloadsTest {

    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private val notes = FakeNotes()
    private var seen: Long? = 0
    private var told = 0
    private val downloads = NewDownloads(
        notes,
        object : NewDownloads.LastSeen {
            override fun get() = seen
            override fun set(id: Long) {
                seen = id
            }
        },
        { told++ },
        Clock.fixed(now, ZoneOffset.UTC),
    )

    private fun add(folder: String, name: String = "a.pdf", daysOld: Long = 0, status: IndexStatus = IndexStatus.TEXT) {
        val id = notes.files.size + 1L
        notes.files += FileItem(id, "/s/$folder/$name", name, extensionOf(name), folder, 1, now.minusSeconds(daysOld * 86_400), indexStatus = status)
    }

    @Test
    fun filesFromBeforeTheFirstRunAreNeverAskedAbout() = runTest {
        seen = null
        add("Download")
        downloads.notice()
        downloads.notice()

        assertThat(notes.noticed).isEmpty()
        assertThat(told).isEqualTo(0)
    }

    @Test
    fun onlyRecentDocumentsTheUserReceivedAreNoticed() = runTest {
        add("Download")
        add("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents", "b.docx")
        add("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Sent")
        add("Documents/Sem 5")
        add("Download", "movie.mp4")
        add("Download", "old.pdf", daysOld = 30)
        add("Download/Telegram", "c.pptx")
        downloads.notice()

        assertThat(notes.noticed).containsExactly(1L, 2L, 7L)
        assertThat(told).isEqualTo(1)

        downloads.notice()
        assertThat(told).isEqualTo(1)
    }

    @Test
    fun aFileNotReadYetWaitsForTheNextRun() = runTest {
        add("Download")
        add("Download", status = IndexStatus.PENDING)
        downloads.notice()
        assertThat(notes.noticed).containsExactly(1L)

        notes.files[1] = notes.files[1].copy(indexStatus = IndexStatus.TEXT)
        downloads.notice()
        assertThat(notes.noticed).containsExactly(1L, 2L)
    }

    private class FakeNotes : FileNotes {
        val files = mutableListOf<FileItem>()
        val noticed = mutableListOf<Long>()
        override fun observe(): Flow<List<NotedFile>> = emptyFlow()
        override suspend fun notice(ids: Collection<Long>, at: Instant) {
            noticed += ids
        }

        override suspend fun dismissNew(id: Long) = Unit
        override suspend fun keepUntil(id: Long, day: LocalDate?) = Unit
        override suspend fun markReminded(ids: Collection<Long>) = Unit
        override suspend fun keepName(id: Long) = Unit
        override suspend fun newestFileId() = files.maxOfOrNull { it.id } ?: 0
        override suspend fun filesAfter(id: Long) = files.filter { it.id > id }
    }
}
