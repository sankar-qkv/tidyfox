package app.tidyfox.ui.photos.permission

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.tidyfox.ui.theme.TidyfoxTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PermissionScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var allowClicks = 0
    private var settingsClicks = 0

    private fun show(prompt: PermissionPrompt) {
        compose.setContent {
            TidyfoxTheme(dynamicColor = false) {
                PermissionScreen(
                    prompt = prompt,
                    onAllowClick = { allowClicks++ },
                    onOpenSettingsClick = { settingsClicks++ },
                )
            }
        }
    }

    @Test
    fun explainsWhyAndPromisesOfflineAndReview() {
        show(PermissionPrompt.ASK)

        compose.onNodeWithText("Let Tidyfox see your photos and videos").assertIsDisplayed()
        compose.onNodeWithText("Everything stays on this phone", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Nothing is moved or deleted until you review it.").assertIsDisplayed()
    }

    @Test
    fun allowButtonAsksForAccess() {
        show(PermissionPrompt.ASK)

        compose.onNodeWithText("Allow access").performScrollTo().performClick()

        assertThat(allowClicks).isEqualTo(1)
        assertThat(settingsClicks).isEqualTo(0)
        compose.onNodeWithText("Open Settings").assertDoesNotExist()
    }

    @Test
    fun blockedAccessOffersSettingsInstead() {
        show(PermissionPrompt.OPEN_SETTINGS)

        compose.onNodeWithText("Allow access").assertDoesNotExist()
        compose.onNodeWithText("Open Settings").performScrollTo().performClick()

        assertThat(settingsClicks).isEqualTo(1)
        assertThat(allowClicks).isEqualTo(0)
    }
}
