package app.tidyfox.extract

import app.tidyfox.core.db.GroupIndex
import app.tidyfox.core.db.GroupInput
import app.tidyfox.core.db.NewCopySet
import app.tidyfox.core.db.NewSubject
import app.tidyfox.core.db.SavedSubject
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.FileNotFoundException
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
class ContentHasherTest {

    private class HashStore(private val twins: List<FileItem>) : GroupIndex {
        val hashes = HashMap<Long, String>()

        override suspend fun unhashedSizeTwins() = twins
        override suspend fun saveContentHash(file: FileItem, sha256: String) {
            hashes[file.id] = sha256
        }

        override suspend fun libraryStamp() = ""
        override suspend fun inputs() = emptyList<GroupInput>()
        override suspend fun savedSubjects() = emptyList<SavedSubject>()
        override suspend fun save(subjects: List<NewSubject>, copies: List<NewCopySet>, similar: List<List<Long>>, vectors: Map<Long, FloatArray>) = Unit
        override suspend fun rename(subjectId: Long, name: String?) = Unit
        override fun observeSubjects() = emptyFlow<Nothing>()
        override fun observeSubject(id: Long) = emptyFlow<Nothing>()
        override fun observeCopySets() = emptyFlow<Nothing>()
        override fun observeSimilarSets() = emptyFlow<Nothing>()
        override suspend fun vectors() = emptyMap<Long, FloatArray>()
    }

    private fun file(id: Long) = FileItem(id, "/s/$id", "$id", "zip", "s", 3, Instant.EPOCH, indexStatus = IndexStatus.SKIPPED)

    @Test
    fun hashesWhatItCanReadAndSkipsTheRest() = runTest {
        val store = HashStore(listOf(file(1), file(2), file(3)))
        val hasher = ContentHasher(
            store,
            { file -> DocumentSource(null) { if (file.id == 2L) throw FileNotFoundException() else "abc".byteInputStream() } },
            UnconfinedTestDispatcher(),
        )

        hasher.hashSizeTwins(shouldStop = { true })
        assertThat(store.hashes).isEmpty()

        hasher.hashSizeTwins()
        val sha256OfAbc = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertThat(store.hashes).containsExactly(1L, sha256OfAbc, 3L, sha256OfAbc)
    }
}
