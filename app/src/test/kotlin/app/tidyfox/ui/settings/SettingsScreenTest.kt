package app.tidyfox.ui.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.tidyfox.scanner.PickedFolder
import app.tidyfox.settings.AppSettings
import app.tidyfox.settings.Settings
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SettingsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val removed = mutableListOf<PickedFolder>()
    private var changed: Settings? = null

    private fun folder(name: String) = PickedFolder("content://tree/$name", "primary:$name", name)

    private fun show(settings: Settings = Settings(), picked: List<PickedFolder>? = null, allowed: Boolean = true) = compose.setContent {
        SettingsScreen(settings, FolderAccess(picked == null, picked.orEmpty(), {}, {}, { removed += it }), allowed, {}, { changed = it }, {})
    }

    @Test
    fun aSwitchChangesOnlyItsOwnSetting() {
        show()

        compose.onNodeWithText("New downloads").performScrollTo().performClick()
        assertThat(changed).isEqualTo(Settings(askAboutNew = false))
        compose.onNodeWithText("Wallpaper colors").performScrollTo().performClick()
        assertThat(changed).isEqualTo(Settings(wallpaperColors = true))
    }

    @Test
    fun remindersCannotBeSetWhileThePhoneBlocksThem() {
        show(allowed = false)

        compose.onNodeWithText("Allow notifications").performScrollTo().assertExists()
        compose.onNodeWithText("New downloads").assertIsNotEnabled().assertIsOff()
    }

    @Test
    fun aFolderCanBeRemoved() {
        show(picked = listOf(folder("Bills"), folder("Travel")))
        compose.onNodeWithContentDescription("Remove Travel").performClick()
        assertThat(removed).containsExactly(folder("Travel"))
    }

    @Test
    fun theLastFolderCannotBeRemoved() {
        show(picked = listOf(folder("Bills")))

        compose.onNodeWithText("Bills").assertExists()
        compose.onNodeWithContentDescription("Remove Bills").assertDoesNotExist()
    }

    @Test
    fun choicesAreKept() {
        val context = RuntimeEnvironment.getApplication()
        val chosen = Settings(askAboutNew = false, remindDue = true, wallpaperColors = true)

        AppSettings(context).update(chosen)

        assertThat(AppSettings(context).current.value).isEqualTo(chosen)
    }
}
