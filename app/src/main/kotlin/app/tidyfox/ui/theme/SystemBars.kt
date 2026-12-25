package app.tidyfox.ui.theme

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Colors the phone's back and home buttons to be seen on [MaterialTheme]'s
 * surface, which every screen draws right down to the bottom edge. Each screen
 * calls this when it appears, so none has to put anything back.
 */
@Composable
fun MatchNavigationBar() {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    val lightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    LaunchedEffect(window, lightSurface) {
        // Without this Android lays a pale strip under the buttons.
        window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = lightSurface
    }
}
