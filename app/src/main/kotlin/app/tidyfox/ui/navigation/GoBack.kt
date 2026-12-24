package app.tidyfox.ui.navigation

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController

/**
 * Back to the previous screen, for a back arrow. A second quick tap is
 * ignored: it would close the first screen as well and leave an empty window.
 */
fun NavController.goBack() {
    val settled = currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED
    if (settled && previousBackStackEntry != null) popBackStack()
}
