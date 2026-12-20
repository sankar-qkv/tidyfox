package app.tidyfox.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.scanner.access.MediaAccess
import app.tidyfox.scanner.access.MediaPermissions
import app.tidyfox.ui.navigation.TidyfoxNavHost
import app.tidyfox.ui.permission.PermissionScreen
import app.tidyfox.ui.permission.permissionPrompt

/** Root of the UI: the permission screen until media access is granted, then home. */
@Composable
fun TidyfoxApp(viewModel: AppViewModel = hiltViewModel()) {
    val access by viewModel.access.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val context = LocalContext.current

    LifecycleStartEffect(Unit) {
        viewModel.onAppStarted()
        onStopOrDispose {}
    }
    LifecycleResumeEffect(Unit) {
        // Catches access granted or revoked in Settings while we were away.
        viewModel.onAccessMaybeChanged()
        onPauseOrDispose {}
    }

    var requestedThisSession by rememberSaveable { mutableStateOf(false) }
    var canAskAgain by rememberSaveable { mutableStateOf(true) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        requestedThisSession = true
        canAskAgain = activity?.shouldShowRequestPermissionRationale(
            MediaPermissions.primary(Build.VERSION.SDK_INT),
        ) ?: true
        viewModel.onAccessMaybeChanged()
    }
    val requestAccess = {
        permissionLauncher.launch(MediaPermissions.toRequest(Build.VERSION.SDK_INT).toTypedArray())
    }

    when (access) {
        MediaAccess.DENIED -> PermissionScreen(
            prompt = permissionPrompt(requestedThisSession, canAskAgain),
            onAllowClick = requestAccess,
            onOpenSettingsClick = { context.openAppSettings() },
        )
        MediaAccess.FULL, MediaAccess.PARTIAL -> TidyfoxNavHost(
            limitedAccess = access == MediaAccess.PARTIAL,
            onAllowAllClick = requestAccess,
        )
    }
}

private fun Context.openAppSettings() {
    startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
