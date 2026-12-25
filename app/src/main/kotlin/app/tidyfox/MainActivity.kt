package app.tidyfox

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.notify.OpenRequest
import app.tidyfox.settings.AppSettings
import app.tidyfox.ui.TidyfoxRoot
import app.tidyfox.ui.theme.TidyfoxTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settings: AppSettings

    /** The screen a tapped notification asked for, until it is shown. */
    private var openRequest by mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The top of every screen is violet.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Only for a fresh start: after a rotation the screen it led to is already there.
        if (savedInstanceState == null) openRequest = requestIn(intent)
        setContent {
            val chosen by settings.current.collectAsStateWithLifecycle()
            TidyfoxTheme(dynamicColor = chosen.wallpaperColors) {
                TidyfoxRoot(openRequest, onOpened = { openRequest = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequest = requestIn(intent)
    }

    private fun requestIn(intent: Intent): OpenRequest? =
        OpenRequest.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_OPEN) }

    internal companion object {
        const val EXTRA_OPEN = "open"
    }
}
