package app.tidyfox.ui.file

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
class FileScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val doc = DocText(
        pageCount = 30, ocrPages = emptyList(), title = "Computer Networks", titleSource = TitleSource.FIRST_SLIDE,
        keyPhrases = listOf("congestion control"), charCount = 1, extractorVersion = 2, extractedAt = Instant.EPOCH, extractMillis = 1,
    )

    @Test
    fun showsTheCardAndHandsTheFileToOtherApps() {
        val item = IndexedDoc(docFile(3, name = "cn.pptx", folder = "Documents/Sem 5"), doc)
        var opened: IndexedDoc? = null
        var shown: IndexedDoc? = null
        compose.setContent { FileScreen(FileUiState(item, loading = false), SnackbarHostState(), {}, { opened = it }, { shown = it }) }

        // The first page sits on top; the small test screen has to scroll to the rest.
        compose.onNodeWithText("Computer Networks").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("PPTX, 30 slides", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Documents/Sem 5, modified Nov 2024").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Open").performScrollTo().performClick()
        compose.onNodeWithText("Show in folder").performScrollTo().performClick()
        assertThat(opened).isEqualTo(item)
        assertThat(shown).isEqualTo(item)
    }

    @Test
    fun aPickedFolderFileHasNoFolderButton() {
        val picked = docFile(4).copy(path = "content://com.android.externalstorage.documents/document/primary%3Aa.pdf")
        compose.setContent { FileScreen(FileUiState(IndexedDoc(picked, doc), loading = false), SnackbarHostState(), {}, {}, {}) }

        compose.onNodeWithText("Open").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Show in folder").assertDoesNotExist()
    }

    @Test
    fun aFileThatIsGoneSaysSo() {
        compose.setContent { FileScreen(FileUiState(null, loading = false), SnackbarHostState(), {}, {}, {}) }

        compose.onNodeWithText("This file is no longer here.").assertIsDisplayed()
    }
}
