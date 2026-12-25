package app.tidyfox.index

import app.tidyfox.core.db.ChunkVector
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.GroupInput
import app.tidyfox.core.db.NewCopySet
import app.tidyfox.core.db.NewSubject
import app.tidyfox.core.db.SavedSubject
import app.tidyfox.core.db.SearchChunk
import app.tidyfox.core.model.file.FileItem
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
class LibraryGrouperTest {

    private class RecordingGroups : GroupIndex {
        var stamp = "1"
        var files = emptyList<GroupInput>()
        var saved = emptyList<SavedSubject>()
        var subjects = emptyList<NewSubject>()
        var copies = emptyList<NewCopySet>()
        var similar = emptyList<List<Long>>()
        var vectors = emptyMap<Long, FloatArray>()
        var saves = 0

        override suspend fun libraryStamp() = stamp
        override suspend fun inputs() = files
        override suspend fun savedSubjects() = saved
        override suspend fun vectors() = vectors
        override suspend fun save(subjects: List<NewSubject>, copies: List<NewCopySet>, similar: List<List<Long>>, vectors: Map<Long, FloatArray>) {
            this.subjects = subjects
            this.copies = copies
            this.similar = similar
            this.vectors = vectors
            saves++
        }

        override suspend fun unhashedSizeTwins() = emptyList<FileItem>()
        override suspend fun saveContentHash(file: FileItem, sha256: String) = Unit
        override suspend fun rename(subjectId: Long, name: String?) = Unit
        override fun observeSubjects() = emptyFlow<Nothing>()
        override fun observeSubject(id: Long) = emptyFlow<Nothing>()
        override fun observeCopySets() = emptyFlow<Nothing>()
        override fun observeSimilarSets() = emptyFlow<Nothing>()
    }

    private val sql = "normalization schema relation tuple join index transaction query "
    private val cells = "enzyme membrane nucleus protein mitosis osmosis tissue ribosome "

    /** Files 1 to 3 are about databases, 4 to 6 about biology; each has a word of its own per line. */
    private val texts = (1L..6).associateWith { id -> (1..10).joinToString(" ") { "${if (id <= 3) sql else cells}only${id}x$it" } }.toMutableMap()
    private val groups = RecordingGroups().apply { files = texts.keys.map(::input) }
    private val embedder = FakeEmbedder(Query.words(sql).toSet(), Query.words(cells).toSet())
    private val unembedded = HashSet<Long>()
    private var storedStamp: String? = null

    private fun input(id: Long) = GroupInput(id, "f$id.pdf", null, "Docs", Instant.ofEpochSecond(id * 86_400), false, null, 1, true)

    private fun grouper(): LibraryGrouper {
        val search = FakeSearchIndex(texts.map { (id, text) -> SearchChunk(id, id, 1, text) })
        texts.filterKeys { it !in unembedded }.forEach { (id, text) ->
            val embedding = embedder.passage(text)
            search.vectors[id] = ChunkVector(id, id, embedding.vector, embedding.scale)
        }
        val stamp = object : LibraryGrouper.LastStamp {
            override fun get() = storedStamp

            override fun set(stamp: String) {
                storedStamp = stamp
            }
        }
        return LibraryGrouper(groups, { listOf(texts.getValue(it)) }, search, stamp, UnconfinedTestDispatcher())
    }

    @Test
    fun groupsOnceAndAgainOnlyWhenTheLibraryChanged() = runTest {
        assertThat(grouper().groupIfNeeded()).isTrue()
        assertThat(groups.subjects.map { it.fileIds.toSet() }).containsExactly(setOf(1L, 2L, 3L), setOf(4L, 5L, 6L))
        assertThat(groups.vectors.keys).isEqualTo(texts.keys)

        assertThat(grouper().groupIfNeeded()).isFalse()
        groups.stamp = "2"
        assertThat(grouper().groupIfNeeded()).isTrue()
        assertThat(groups.saves).isEqualTo(2)
    }

    @Test
    fun aStoppedRunSavesNothingAndIsDoneAgain() = runTest {
        assertThat(grouper().groupIfNeeded { true }).isFalse()
        assertThat(groups.saves).isEqualTo(0)
        assertThat(grouper().groupIfNeeded()).isTrue()
    }

    @Test
    fun aSubjectKeepsTheIdOfTheSavedOneItContinues() = runTest {
        groups.saved = listOf(SavedSubject(70, "Biology", false, setOf(5, 6)), SavedSubject(71, "Mixed", false, setOf(4)))

        grouper().groupIfNeeded()

        assertThat(groups.subjects.single { 5L in it.fileIds }.id).isEqualTo(70)
        assertThat(groups.subjects.single { 1L in it.fileIds }.id).isNull()
    }

    @Test
    fun filesOfANamedSubjectStayEvenWhileTheirVectorsAreMissing() = runTest {
        unembedded += listOf(3L, 4L)
        groups.saved = listOf(SavedSubject(70, "SQL", true, setOf(1, 2, 3)), SavedSubject(71, "Cell", true, setOf(4)))

        grouper().groupIfNeeded()

        assertThat(groups.subjects.single { it.id == 70L }.fileIds).containsExactly(1L, 2L, 3L)
        assertThat(groups.subjects.single { it.id == 71L }).isEqualTo(NewSubject(71, "Cell", listOf(4)))
    }

    @Test
    fun findsCopiesAndLeavesThemOutOfMoreLikeThis() = runTest {
        texts[7] = texts.getValue(1)
        groups.files = texts.keys.map(::input)

        grouper().groupIfNeeded()

        val set = groups.copies.single()
        assertThat(set.keepId).isEqualTo(7)
        assertThat(set.copies.map { it.fileId to it.match }).containsExactly(1L to CopyMatch.SAME_TEXT)

        groups.vectors = mapOf(1L to floatArrayOf(1f, 0f), 2L to floatArrayOf(0.8f, 0.6f), 3L to floatArrayOf(0.8f, 0.6f), 4L to floatArrayOf(0f, 1f), 7L to floatArrayOf(1f, 0f))
        val similar = SimilarFiles(groups, UnconfinedTestDispatcher())
        assertThat(similar.of(1, except = setOf(7))).containsExactly(2L)
        assertThat(similar.of(99)).isEmpty()
    }
}
