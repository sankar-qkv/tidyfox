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
import app.tidyfox.notify.OpenRequest
import app.tidyfox.ui.TidyfoxRoot
import app.tidyfox.ui.theme.TidyfoxTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** The screen a tapped notification asked for, until it is shown. */
    private var openRequest by mutableStateOf<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The top of every screen is violet, by day and by night.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Only for a fresh start: after a rotation the screen it led to is already there.
        if (savedInstanceState == null) openRequest = requestIn(intent)
        setContent {
            TidyfoxTheme {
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
