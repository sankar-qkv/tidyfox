package app.tidyfox.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GoBackTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aDoubleTapOnBackNeverLeavesAnEmptyWindow() {
        lateinit var nav: NavHostController
        compose.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = "home") {
                composable("home") { Text("Home") }
                composable("list") { Text("List") }
                composable("file") { Text("File") }
            }
        }
        compose.runOnIdle { nav.navigate("list") }
        compose.runOnIdle { nav.navigate("file") }
        compose.onNodeWithText("File").assertIsDisplayed()

        compose.runOnIdle {
            nav.goBack()
            nav.goBack()
        }
        compose.onNodeWithText("List").assertIsDisplayed()

        repeat(3) { compose.runOnIdle { nav.goBack() } }
        compose.onNodeWithText("Home").assertIsDisplayed()
    }
}
