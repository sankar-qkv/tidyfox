package app.tidyfox.ui.documents

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class DocumentsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val card = IndexedDoc(
        docFile(7, name = "dbms_u2.pdf"),
        DocText(
            pageCount = 12, ocrPages = emptyList(), title = "Database Normalization", titleSource = TitleSource.METADATA,
            keyPhrases = listOf("functional dependency", "BCNF"), charCount = 1, extractorVersion = 2,
            extractedAt = Instant.EPOCH, extractMillis = 1,
        ),
    )

    @Test
    fun aCardShowsTitleFactsAndKeyPhrasesAndOpensTheFile() {
        var opened: Long? = null
        compose.setContent { DocumentsScreen(DocumentsUiState(listOf(card), loading = false), {}, { opened = it }) }

        compose.onNodeWithText("Database Normalization").assertIsDisplayed()
        compose.onNodeWithText("PDF · 12 pages · modified Nov 2024").assertIsDisplayed()
        compose.onNodeWithText("functional dependency · BCNF").assertIsDisplayed()
        compose.onNodeWithText("Database Normalization").performClick()
        assertThat(opened).isEqualTo(7)
    }

    @Test
    fun saysSoWhileNothingIsReadYet() {
        compose.setContent { DocumentsScreen(DocumentsUiState(emptyList(), isIndexing = true, loading = false), {}, {}) }

        compose.onNodeWithText("Tidyfox is reading your documents. Each one appears here once it is read.").assertIsDisplayed()
    }
}
