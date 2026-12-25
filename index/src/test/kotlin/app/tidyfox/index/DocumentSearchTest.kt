package app.tidyfox.index

import app.tidyfox.analyzers.command.TopicWords
import app.tidyfox.core.db.SearchChunk
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentSearchTest {

    private val docs = listOf(doc(1, "os.pdf", 900), doc(2, "food.docx", 300), doc(3, "scan0042.pdf", 500), doc(4, "scan0042 (1).pdf", 500))
    private val index = FakeSearchIndex(
        listOf(
            SearchChunk(10, 1, 1, "operating systems introduction"),
            SearchChunk(11, 1, 7, "a deadlock is a circular wait"),
            SearchChunk(20, 2, 1, "recipe for rice"),
            SearchChunk(30, 3, 2, "hotel booking receipt"),
            SearchChunk(40, 4, 2, "hotel booking receipt"),
        ),
    )
    private val embedder = FakeEmbedder(setOf("deadlock", "stuck", "processes"), setOf("recipe", "rice", "cooking"), setOf("hotel", "stay"))
    private val dispatcher = UnconfinedTestDispatcher()
    private val search = DocumentSearch(index, flowOf(docs), embedder, dispatcher)

    private fun doc(id: Long, name: String, chars: Int) = IndexedDoc(
        FileItem(id, "/s/$name", name, name.substringAfterLast('.'), "Docs", 100, Instant.EPOCH, indexStatus = IndexStatus.TEXT),
        DocText(
            pageCount = 9, ocrPages = emptyList(), title = "Doc $id", titleSource = TitleSource.METADATA,
            charCount = chars, extractorVersion = 1, extractedAt = Instant.EPOCH, extractMillis = 1,
        ),
    )

    @Test
    fun wordSearchWorksBeforeAnyVectorIsReady() = runTest(dispatcher) {
        val found = search.search("deadlock").single()

        assertThat(found.item.file.id).isEqualTo(1)
        assertThat(found.page).isEqualTo(7)
        assertThat(found.highlights.map { found.snippet.substring(it) }).containsExactly("deadlock")
    }

    @Test
    fun meaningFindsAPageThatSharesNoWord() = runTest(dispatcher) {
        VectorBuilder(index, embedder, dispatcher).build()

        val found = search.search("cooking ").first()

        assertThat(found.item.file.id).isEqualTo(2)
        assertThat(found.highlights).isEmpty()
    }

    @Test
    fun copiesAreOneResult() = runTest(dispatcher) {
        val found = search.search("hotel receipt ").single()

        assertThat(found.copies).isEqualTo(1)
    }

    @Test
    fun aFileFoundOnlyByNameHasNoPage() = runTest(dispatcher) {
        val found = search.search("food ").single()

        assertThat(found.item.file.id).isEqualTo(2)
        assertThat(found.page).isNull()
        assertThat(found.snippet).isEmpty()
    }

    @Test
    fun mentionsListCopiesAndNeedEveryWordInOnePassage() = runTest(dispatcher) {
        assertThat(search.mentions(listOf(TopicWords.of("hotel receipts")!!)) { true }).containsExactly(3L, 2, 4L, 2)
        assertThat(search.mentions(listOf(TopicWords.of("deadlock introduction")!!)) { true }).isEmpty()
        assertThat(search.mentions(listOf(TopicWords.of("hotel")!!)) { it.id != 3L }).containsExactly(4L, 2)
    }

    @Test
    fun mentionsHaveNoLimit() = runTest(dispatcher) {
        val many = (1L..120L).map { doc(it, "$it.pdf", it.toInt()) }
        val all = DocumentSearch(FakeSearchIndex(many.map { SearchChunk(it.file.id, it.file.id, 1, "water cycle") }), flowOf(many), embedder, dispatcher)

        assertThat(all.mentions(listOf(TopicWords.of("water")!!)) { true }).hasSize(120)
    }

    @Test
    fun nothingToSearchForFindsNothing() = runTest(dispatcher) {
        assertThat(search.search("  ?! ")).isEmpty()
    }

    @Test
    fun theBuilderResumesWhereItStoppedAndFreesTheModel() = runTest(dispatcher) {
        val builder = VectorBuilder(index, embedder, dispatcher)

        assertThat(builder.build(shouldStop = { embedder.passages >= 2 })).isEqualTo(2)
        assertThat(embedder.closed).isTrue()
        assertThat(builder.build()).isEqualTo(3)
        assertThat(index.vectors.keys).containsExactly(10L, 11L, 20L, 30L, 40L)
    }

    @Test
    fun theBuilderRestsOnlyAfterSaving() = runTest(dispatcher) {
        val unsaved = mutableListOf<Int>()

        VectorBuilder(index, embedder, dispatcher).build(rest = { unsaved += embedder.passages - index.vectors.size })

        assertThat(unsaved).isNotEmpty()
        assertThat(unsaved.distinct()).containsExactly(0)
    }
}
