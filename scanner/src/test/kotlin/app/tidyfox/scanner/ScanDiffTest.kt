package app.tidyfox.scanner

import app.tidyfox.core.db.IndexedStamp
import app.tidyfox.core.model.file.FileStamp
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class ScanDiffTest {

    private val t = Instant.ofEpochSecond(1_700_000_000)
    private fun found(path: String, size: Long = 1, at: Instant = t) = FileStamp(path, path, "pdf", "", size, at)
    private fun indexed(id: Long, path: String, size: Long = 1, at: Instant = t) = IndexedStamp(id, path, size, at)

    @Test
    fun unchangedFilesProduceNoChanges() {
        assertThat(diff(listOf(indexed(1, "/a")), listOf(found("/a"))).isEmpty).isTrue()
    }

    @Test
    fun sortsFilesIntoNewChangedAndGone() {
        val changes = diff(
            indexed = listOf(indexed(1, "/same"), indexed(2, "/bigger"), indexed(3, "/touched"), indexed(4, "/gone")),
            found = listOf(found("/same"), found("/bigger", size = 9), found("/touched", at = t.plusSeconds(1)), found("/new")),
        )

        assertThat(changes.added.map { it.path }).containsExactly("/new")
        assertThat(changes.changed.map { it.id }).containsExactly(2L, 3L)
        assertThat(changes.removedIds).containsExactly(4L)
    }

    @Test
    fun aPathListedTwiceIsAddedOnce() {
        assertThat(diff(emptyList(), listOf(found("/a"), found("/a"))).added).hasSize(1)
    }
}
