package app.tidyfox.ui.groups

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import app.tidyfox.core.db.CopyFile
import app.tidyfox.core.db.CopyMatch
import app.tidyfox.core.db.CopySetFiles
import app.tidyfox.core.db.SubjectFiles
import app.tidyfox.core.model.text.IndexedDoc
import app.tidyfox.ui.docFile
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val set = CopySetFiles(
        IndexedDoc(docFile(1, name = "v2.pdf"), null),
        listOf(CopyFile(IndexedDoc(docFile(2, name = "v1.pdf"), null), CopyMatch.PART_OF_KEPT, 1_250)),
    )

    @Test
    fun copiesSayWhyAndTheLastUntickedFileCannotBeTicked() {
        var toggled: Long? = null
        compose.setContent {
            CopiesScreen(CopiesUiState(listOf(set), selected = setOf(2), loading = false), {}, {}, { toggled = it.id }, {}, {}, {})
        }

        compose.onNodeWithText("Keep, the newest, Documents", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("The file to keep has 1,250 more words", substring = true, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("select1").assertIsNotEnabled()
        compose.onNodeWithTag("select2").performScrollTo().performClick()
        assertThat(toggled).isEqualTo(2)
    }

    @Test
    fun similarFilesHaveNoCheckbox() {
        val similar = listOf(IndexedDoc(docFile(7, name = "sheet a.pdf"), null), IndexedDoc(docFile(8, name = "sheet b.pdf"), null))
        compose.setContent { CopiesScreen(CopiesUiState(similar = listOf(similar), loading = false), {}, {}, {}, {}, {}, {}) }

        compose.onNodeWithText("Similar, but not the same").assertIsDisplayed()
        compose.onNodeWithTag("select7").assertDoesNotExist()
    }

    @Test
    fun subjectsShowHowManyFilesAndOldOnesTheirMonth() {
        var old by mutableStateOf(false)
        val subjects = listOf(subject(1, "SQL · Keys", "2024-11-02"), subject(2, "Networks", "2026-11-02"))
        compose.setContent { SubjectsScreen(SubjectsUiState(subjects, oldOnly = old, loading = false), {}, {}) }

        compose.onAllNodesWithText("3 files", useUnmergedTree = true).assertCountEquals(2)
        old = true
        compose.onNodeWithText("Nov 2024", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aSubjectCanBeRenamedAndOnlyAnOldOneOffersReview() {
        var name: String? = null
        val content = SubjectFiles(subject(1, "SQL · Keys", "2026-11-02"), listOf(IndexedDoc(docFile(1), null)))
        compose.setContent { SubjectScreen(SubjectUiState(content, loading = false), {}, {}, { name = it }, {}) }

        compose.onNodeWithText("Archive or trash…").assertDoesNotExist()
        compose.onNodeWithText("Rename topic").performScrollTo().performClick()
        compose.onNodeWithTag("subjectName").performTextReplacement("DBMS")
        compose.onNodeWithText("Save").performClick()
        assertThat(name).isEqualTo("DBMS")
    }
}
