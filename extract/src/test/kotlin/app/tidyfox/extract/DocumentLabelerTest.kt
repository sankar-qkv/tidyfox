package app.tidyfox.extract

import app.tidyfox.analyzers.preview.TitlePicker
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.file.IndexStatus
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.TextChunk
import app.tidyfox.core.model.text.TitleCandidate
import app.tidyfox.core.model.text.TitleSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class) // UnconfinedTestDispatcher
class DocumentLabelerTest {

    private val index = InMemoryTextIndex()
    private val rules = object : DocumentLabeler.RulesVersion {
        var stored = 0

        override fun get() = stored

        override fun set(version: Int) {
            stored = version
        }
    }
    private val labeler = DocumentLabeler(index, UnconfinedTestDispatcher(), rules)

    private val collegeHeader = TitleCandidate("Tidyfox Institute of Technology", TitleSource.LARGEST_TEXT)

    private fun doc(id: Long, name: String, text: String, vararg candidates: TitleCandidate) {
        index.files[id] = FileItem(
            id = id, path = "/s/$name", name = name, ext = name.substringAfterLast('.'), folder = "s",
            sizeBytes = 1, dateModified = Instant.EPOCH, indexStatus = IndexStatus.TEXT,
        )
        index.docs[id] = DocText(
            pageCount = 1, ocrPages = emptyList(), title = null, titleCandidates = candidates.toList(),
            charCount = text.length, extractorVersion = DocumentIndexer.EXTRACTOR_VERSION, extractedAt = Instant.EPOCH,
            extractMillis = 1,
        )
        index.chunks[id] = listOf(TextChunk(1, 0, text, 10))
    }

    private fun library() {
        doc(1, "dbms.pdf", "Normalization removes redundancy.\nfunctional dependency\nfunctional dependency\nUniversity notes", collegeHeader)
        doc(2, "os.pdf", "Deadlock needs mutual exclusion.\nDeadlock avoidance\nUniversity notes", collegeHeader,
            TitleCandidate("Process Synchronisation", TitleSource.FIRST_SLIDE))
        doc(3, "Sorting_algorithms.pdf", "Merge sort\nQuick sort\nUniversity notes", collegeHeader)
    }

    @Test
    fun aHeaderManyFilesShareIsNotTheirTitle() = runTest {
        library()

        assertThat(labeler.labelIfNeeded()).isEqualTo(3)

        assertThat(index.labels.getValue(1).title).isEqualTo("dbms")
        assertThat(index.labels.getValue(1).titleSource).isEqualTo(TitleSource.FILE_NAME)
        assertThat(index.labels.getValue(2).title).isEqualTo("Process Synchronisation")
        assertThat(index.labels.getValue(3).title).isEqualTo("Sorting algorithms")
    }

    @Test
    fun keyPhrasesFavourWhatSetsAFileApart() = runTest {
        library()

        labeler.labelAll()

        val phrases = index.labels.getValue(1).keyPhrases!!
        assertThat(phrases.first()).isEqualTo("functional dependency")
        assertThat(phrases.take(2)).doesNotContain("university notes")
    }

    @Test
    fun titlesAloneLeaveTheKeyPhrasesForLater() = runTest {
        library()

        labeler.titleIfNeeded()

        assertThat(index.labels.getValue(2).title).isEqualTo("Process Synchronisation")
        assertThat(index.labels.getValue(2).keyPhrases).isNull()
        assertThat(labeler.labelIfNeeded()).isEqualTo(3)
        assertThat(index.labels.getValue(2).keyPhrases).isNotEmpty()
    }

    @Test
    fun nothingToDoOnceEveryFileIsLabelled() = runTest {
        library()
        labeler.labelAll()

        assertThat(labeler.labelIfNeeded()).isEqualTo(0)
    }

    @Test
    fun newerTitleRulesRelabelWithoutAnyNewFile() = runTest {
        library()
        labeler.labelAll()
        rules.stored = TitlePicker.VERSION - 1

        assertThat(labeler.labelIfNeeded()).isEqualTo(3)
        assertThat(rules.stored).isEqualTo(TitlePicker.VERSION)
    }

    @Test
    fun newerTitleRulesKeepTheKeyPhrases() = runTest {
        library()
        labeler.labelAll()
        val before = index.labels.getValue(1).keyPhrases
        rules.stored = TitlePicker.VERSION - 1

        labeler.labelIfNeeded()

        assertThat(before).isNotEmpty()
        assertThat(index.labels.getValue(1).keyPhrases).isEqualTo(before)
    }

    @Test
    fun stoppedDuringKeyPhrasesTheTitlesAreAlreadySaved() = runTest {
        library()
        var calls = 0

        assertThat(labeler.labelAll(shouldStop = { calls++ >= 4 })).isEqualTo(0)

        assertThat(index.labels.getValue(2).title).isEqualTo("Process Synchronisation")
        assertThat(index.labels.getValue(2).keyPhrases).isNull()
        assertThat(index.needsLabels()).isTrue() // the next run picks the key phrases
        assertThat(labeler.labelIfNeeded()).isEqualTo(3)
        assertThat(index.labels.getValue(2).keyPhrases).isNotEmpty()
    }

    @Test
    fun stoppedDuringTitlesNothingIsSaved() = runTest {
        library()
        var calls = 0

        assertThat(labeler.labelAll(shouldStop = { calls++ >= 1 })).isEqualTo(0)
        assertThat(index.labels).isEmpty()
    }
}
