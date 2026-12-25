package app.tidyfox.index

import app.tidyfox.analyzers.command.Command
import app.tidyfox.analyzers.command.CommandAction
import app.tidyfox.analyzers.command.CommandPlace
import app.tidyfox.analyzers.command.CommandType
import app.tidyfox.analyzers.command.DateSpan
import app.tidyfox.core.db.CopyFile
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.CopySetFiles
import app.tidyfox.core.db.FileIndex
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.SearchChunk
import app.tidyfox.core.db.Subject
import app.tidyfox.core.db.SubjectFiles
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.file.extensionOf
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class CommandFinderTest {

    private val dbms = doc(1, "DBMS unit 1.pdf", "Normal forms", "2025-03-01")
    private val keys = doc(2, "2547.pdf", "Keys", "2025-04-01")
    private val osSlides = doc(3, "os deadlock.pptx", "Deadlock", "2026-09-10", folder = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents")
    private val mentions = doc(4, "cloud.pdf", "Cloud storage", "2026-09-01", size = 90_000_000)
    private val photo = doc(5, "dbms board.jpg", null, "2025-03-02")
    private val favorite = doc(6, "dbms summary.pdf", "Summary", "2025-03-03", favorite = true)
    private val library = listOf(dbms, keys, osSlides, mentions, photo, favorite)

    private val subject = Subject(7, "Database · DBMS · Model", false, 1, 100, Instant.EPOCH, Instant.EPOCH)
    private val search = DocumentSearch(
        FakeSearchIndex(listOf(SearchChunk(40, 4, 3, "a dbms runs in the cloud"), SearchChunk(10, 1, 1, "dbms normal forms"))),
        flowOf(library), FakeEmbedder(setOf("nothing")), UnconfinedTestDispatcher(),
    )
    private var copySets = emptyList<CopySetFiles>()
    private var vectors = emptyMap<Long, FloatArray>()
    private val finder by lazy { LibraryCommandFinder(fileIndex(), flowOf(library), groupIndex(), search) { ZoneOffset.UTC } }

    private fun doc(id: Long, name: String, title: String?, modified: String, folder: String = "Download", size: Long = 1_000, favorite: Boolean = false) = IndexedDoc(
        FileItem(
            id, "/s/$folder/$name", name, extensionOf(name), folder, size, Instant.parse("${modified}T12:00:00Z"),
            indexStatus = IndexStatus.TEXT, isFavorite = favorite,
        ),
        title?.let {
            DocText(
                pageCount = 9, ocrPages = emptyList(), title = it, titleSource = TitleSource.METADATA,
                charCount = 1000 + id.toInt(), extractorVersion = 1, extractedAt = Instant.EPOCH, extractMillis = 1,
            )
        },
    )

    private inline fun <reified T : Any> answering(crossinline answer: (String) -> Any): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ -> answer(method.name) } as T

    private fun fileIndex(): FileIndex = answering { flowOf(library.map { it.file }) }

    private fun groupIndex(): GroupIndex = answering { name ->
        when (name) {
            "observeSubjects" -> flowOf(listOf(subject))
            "observeSubject" -> flowOf(SubjectFiles(subject, listOf(keys)))
            "vectors" -> vectors
            else -> flowOf(copySets)
        }
    }

    private fun CommandMatches.ids() = files.map { it.file.id }

    @Test
    fun aChangeTakesFilesNamedAfterTheTopicAndOnlyOffersTheRest() = runTest {
        val matches = finder.find(Command(CommandAction.TRASH, topic = "DBMS"), null)

        assertThat(matches.ids()).containsExactly(1L, 2L)
        assertThat(matches.files.single { it.file.id == 2L }.why).isEqualTo(WhyFound.InSubject(subject))
        assertThat(matches.maybe.map { it.file.id }).containsExactly(4L)
        assertThat(matches.maybe.single().why).isEqualTo(WhyFound.InText(3))
        assertThat(matches.favoritesLeftOut).isEqualTo(1)
    }

    @Test
    fun findingListsWhatSearchFindsAndWhatIsNamedAfterTheTopic() = runTest {
        val matches = finder.find(Command(CommandAction.FIND, topic = "dbms"), null)

        assertThat(matches.ids()).containsExactly(1L, 4L, 6L, 2L)
        assertThat(matches.files.single { it.file.id == 4L }.why).isEqualTo(WhyFound.InText(3))
        assertThat(matches.maybe).isEmpty()
    }

    @Test
    fun aFileWithOnlySomeOfTheWordsIsSimilarNotFound() = runTest {
        val matches = finder.find(Command(CommandAction.FIND, topic = "dbms cloud"), null)

        assertThat(matches.ids()).containsExactly(4L)
        assertThat(matches.maybe.map { it.why }.distinct()).containsExactly(WhyFound.Similar)
        assertThat(matches.maybe.map { it.file.id }).contains(1L)
    }

    @Test
    fun similarFilesAreCloseInMeaningToTheFoundOnes() = runTest {
        vectors = mapOf(4L to floatArrayOf(1f, 0f), 1L to floatArrayOf(0f, 1f), 6L to floatArrayOf(0.8f, 0.6f))

        val matches = finder.find(Command(CommandAction.FIND, topic = "dbms cloud"), null)

        assertThat(matches.maybe.map { it.file.id }).contains(6L)
        assertThat(matches.maybe.map { it.file.id }).doesNotContain(1L)
    }

    @Test
    fun aChangeOffersNoFileThatIsOnlySimilar() = runTest {
        assertThat(finder.find(Command(CommandAction.TRASH, topic = "dbms cloud"), null).maybe.map { it.file.id }).containsExactly(4L)
    }

    @Test
    fun withoutATypeOnlyDocumentsAreMeant() = runTest {
        val march = DateSpan(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 4, 1))

        assertThat(finder.find(Command(CommandAction.ARCHIVE), march).ids()).containsExactly(1L)
        assertThat(finder.find(Command(CommandAction.ARCHIVE, types = setOf(CommandType.IMAGE)), march).ids()).containsExactly(5L)
    }

    @Test
    fun placeAndSizeNarrowTheFiles() = runTest {
        assertThat(finder.find(Command(CommandAction.FIND, place = CommandPlace.WhatsApp), null).ids()).containsExactly(3L)
        assertThat(finder.find(Command(CommandAction.FIND, place = CommandPlace.Folder("whatsapp documents")), null).ids()).containsExactly(3L)
        assertThat(finder.find(Command(CommandAction.FIND, minBytes = 50_000_000), null).ids()).containsExactly(4L)
        assertThat(finder.find(Command(CommandAction.FIND, largestFirst = true), null).ids().first()).isEqualTo(4L)
    }

    @Test
    fun copiesNeverIncludeTheFileToKeep() = runTest {
        copySets = listOf(CopySetFiles(dbms, listOf(CopyFile(keys, CopyMatch.SAME_FILE, 0))))

        val matches = finder.find(Command(CommandAction.TRASH, copiesOnly = true), null)

        assertThat(matches.ids()).containsExactly(2L)
        assertThat(matches.keepSets).containsExactly(setOf(1L, 2L))
    }

    @Test
    fun aListOfTopicsIsReadAsSeveralWhenNoFileHasThemAll() = runTest {
        assertThat(finder.find(Command(CommandAction.ARCHIVE, topic = "dbms and os"), null).ids()).containsExactly(1L, 2L, 3L)
    }

    @Test
    fun aTopicNoFileIsNamedAfterChangesNothing() = runTest {
        val matches = finder.find(Command(CommandAction.TRASH, topic = "cloud dbms"), null)

        assertThat(matches.files).isEmpty()
        assertThat(matches.maybe).isNotEmpty()
    }
}
