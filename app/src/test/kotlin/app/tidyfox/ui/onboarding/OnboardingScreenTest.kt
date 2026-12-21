package app.tidyfox.ui.onboarding

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun explainsThenOffersAllFilesAccessOrTheFolderPicker() {
        var allFiles = 0
        var folder = 0
        compose.setContent { OnboardingScreen({ allFiles++ }, { folder++ }) }

        compose.onNodeWithText("Everything stays on this phone").performScrollTo()
        compose.onNodeWithText("Allow access to all files").performScrollTo().performClick()
        compose.onNodeWithText("Pick folders instead").performScrollTo().performClick()

        assertThat(allFiles).isEqualTo(1)
        assertThat(folder).isEqualTo(1)
    }
}
