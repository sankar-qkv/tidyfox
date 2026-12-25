package app.tidyfox.ui.downloads

import android.app.NotificationManager
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import app.tidyfox.core.db.NotedFile
import app.tidyfox.notify.AndroidNotifier
import app.tidyfox.settings.AppSettings
import app.tidyfox.settings.Settings
import com.google.common.truth.Truth.assertThat
import java.time.Instant
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class DownloadScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test
    fun aNewFileShowsBothQuestions() {
        val file = NewFile(received(1, title = "Computer Networks"), "Computer Networks.pdf")
        var kept: KeepFor? = null
        var renamed: NewFile? = null
        compose.setContent {
            NewFilesScreen(NewFilesUiState(listOf(file), loading = false), SnackbarHostState(), {}, {}, { renamed = it }, { _, choice -> kept = choice }, {})
        }

        scrollTo("Rename to Computer Networks.pdf")
        compose.onNodeWithText("Rename to Computer Networks.pdf").performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("6 months"))
        compose.onNodeWithText("6 months").performClick()
        assertThat(renamed).isEqualTo(file)
        assertThat(kept).isEqualTo(KeepFor.SIX_MONTHS)
    }

    @Test
    fun aChatFileIsWarnedAboutBeforeItMoves() {
        var name: String? = null
        compose.setContent { RenameDialog(RenameUiState.Target(received(1).file, "Networks", toDocuments = true), {}, { name = it }) }

        compose.onNodeWithText("the chat will no longer find it", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("newName").performTextReplacement("Computer Networks")
        compose.onNodeWithText("Move").performClick()
        assertThat(name).isEqualTo("Computer Networks")
    }

    @Test
    fun aChangedFileIsNotTicked() {
        val changed = NotedFile(received(1), keepUntil = LocalDate.parse("2027-01-20"), changedSinceSet = true)
        compose.setContent { KeepUntilScreen(KeepUntilUiState(due = listOf(changed), loading = false), {}, {}, {}, { _, _ -> }, {}) }

        compose.onNode(hasContentDescription("DOC-20261127-WA0001.pdf")).assertIsOff()
        compose.onNodeWithText("changed since you set this", substring = true).assertIsDisplayed()
        compose.onNodeWithTag("review").assertDoesNotExist()
    }

    @Test
    fun oneNewFileGetsButtonsAndSeveralShareANotification() {
        val context = RuntimeEnvironment.getApplication()
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val now = Instant.parse("2026-12-25T10:00:00Z")
        val one = NotedFile(received(1, title = "Computer Networks"), now)

        val settings = AppSettings(context)
        val notifier = AndroidNotifier(context, settings)
        notifier.askAboutNew(listOf(one))
        val single = manager.allNotifications.single()
        assertThat(single.actions.map { it.title.toString() }).containsExactly("1 month", "6 months", "More").inOrder()
        assertThat(single.extras.getCharSequence("android.text").toString()).contains("Computer Networks.pdf")

        notifier.askAboutNew(listOf(one, NotedFile(received(2), now)))
        val several = manager.allNotifications.single()
        assertThat(several.actions).isNull()
        assertThat(several.extras.getCharSequence("android.title").toString()).isEqualTo("2 new documents")

        notifier.clearNew()
        settings.update(Settings(askAboutNew = false, remindDue = false))
        notifier.askAboutNew(listOf(one))
        assertThat(notifier.remindDue(1)).isFalse()
        assertThat(manager.allNotifications).isEmpty()
    }
}
