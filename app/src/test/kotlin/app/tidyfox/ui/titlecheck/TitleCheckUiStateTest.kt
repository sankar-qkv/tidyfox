package app.tidyfox.ui.titlecheck

import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class TitleCheckUiStateTest {

    private fun item(id: Long, source: TitleSource) = IndexedDoc(
        docFile(id),
        DocText(1, emptyList(), "t$id", source, charCount = 1, extractorVersion = 2, extractedAt = Instant.EPOCH, extractMillis = 1),
    )

    @Test
    fun countsOnlyJudgedFilesAndGroupsWrongOnesBySource() {
        val state = TitleCheckUiState(
            sample = listOf(item(1, TitleSource.METADATA), item(2, TitleSource.LARGEST_TEXT), item(3, TitleSource.LARGEST_TEXT), item(4, TitleSource.FILE_NAME)),
            verdicts = mapOf(1L to true, 2L to false, 3L to false, 99L to false),
            loading = false,
        )

        assertThat(state.judged).isEqualTo(3)
        assertThat(state.right).isEqualTo(1)
        assertThat(state.wrongBySource).containsExactly(TitleSource.LARGEST_TEXT, 2)
    }
}
