package app.tidyfox.ui.search

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tidyfox.core.model.file.FileItem
import app.tidyfox.core.model.text.DocText
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.core.model.text.TitleSource
import app.tidyfox.index.SearchResult
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class SearchScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val doc = DocText(
        pageCount = 12, ocrPages = emptyList(), title = "Operating Systems", titleSource = TitleSource.METADATA,
        charCount = 1, extractorVersion = 2, extractedAt = Instant.EPOCH, extractMillis = 1,
    )
    private val result = SearchResult(IndexedDoc(docFile(7, name = "os.pdf"), doc), 7, "a deadlock is a circular wait", listOf(2..9), 1)

    @Test
    fun aResultShowsWhereItMatchedAndOpens() {
        var opened: SearchResult? = null
        compose.setContent { SearchScreen("deadlock", SearchUiState("deadlock", listOf(result)), {}, {}, { opened = it }) }

        compose.onNodeWithText("Page 7 · 1 more copy · os.pdf").assertIsDisplayed()
        compose.onNodeWithText("a deadlock is a circular wait").assertIsDisplayed()
        compose.onNodeWithText("Operating Systems").performClick()
        assertThat(opened).isEqualTo(result)
    }

    @Test
    fun saysWhenNothingMatchesAndHowFarMeaningSearchIs() {
        compose.setContent { SearchScreen("xyz", SearchUiState("xyz", meaningPercent = 40), {}, {}, {}) }

        compose.onNodeWithText("No document matches “xyz”.").assertIsDisplayed()
        compose.onNodeWithText("Search by meaning covers 40%", substring = true).assertIsDisplayed()
    }

    @Test
    fun clearingTheSearchIsReadyForTheNextOne() {
        var query = "deadlock"
        compose.setContent { SearchScreen(query, SearchUiState(), { query = it }, {}, {}) }

        compose.onNodeWithContentDescription("Clear search").performClick()
        assertThat(query).isEmpty()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test
    fun slidesShowTheTextOfTheMatchingSlide() {
        var opened: FileItem? = null
        val slides = docFile(8, name = "os.pptx")
        val state = PageUiState(slides, "Operating Systems", pageCount = 3, text = mapOf(2 to "circular wait"), loading = false)
        compose.setContent { PageScreen(state, 2, "wait", SnackbarHostState(), {}, { opened = it }) }

        compose.onNodeWithText("Slide 2 of 3").assertIsDisplayed()
        compose.onNodeWithText("circular wait").assertIsDisplayed()
        compose.onNodeWithText("Open").performClick()
        assertThat(opened).isEqualTo(slides)
    }
}
