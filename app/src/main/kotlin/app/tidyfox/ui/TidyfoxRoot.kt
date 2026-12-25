package app.tidyfox.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.notify.OpenRequest
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.ui.navigation.TidyfoxNavHost
import app.tidyfox.ui.onboarding.OnboardingScreen
import app.tidyfox.ui.settings.FolderAccess

/** Root of the UI: onboarding until Tidyfox can see some files, then the app. */
@Composable
fun TidyfoxRoot(openRequest: OpenRequest? = null, onOpened: () -> Unit = {}, viewModel: AccessViewModel = hiltViewModel()) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleStartEffect(Unit) {
        viewModel.onAppStarted()
        onStopOrDispose {}
    }
    LifecycleResumeEffect(Unit) {
        // Catches all-files access granted or taken away in Settings while we were away.
        viewModel.onAccessMaybeChanged()
        onPauseOrDispose {}
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.onFolderPicked(uri.toString())
    }
    val allowAllFiles = { context.openAllFilesAccessSettings() }
    val pickFolder = { folderPicker.launch(null) }

    when (access) {
        FileAccess.NONE -> OnboardingScreen(onAllowAllFilesClick = allowAllFiles, onPickFolderClick = pickFolder)
        FileAccess.ALL_FILES, FileAccess.PICKED_FOLDERS -> TidyfoxNavHost(
            folders = FolderAccess(access == FileAccess.ALL_FILES, folders, allowAllFiles, pickFolder, onRemove = { viewModel.onFolderRemoved(it.treeUri) }),
            openRequest = openRequest,
            onOpened = onOpened,
        )
    }
}

/** Opens Tidyfox's own "All files access" switch, or the full list where a phone lacks the direct page. */
private fun Context.openAllFilesAccessSettings() {
    val direct = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", packageName, null))
    try {
        startActivity(direct)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }
}
