package app.tidyfox.ui.photos.common

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.tidyfox.actions.photos.ConsentRequest

/**
 * Opens Android's confirmation dialog when [request] appears. [onLaunched]
 * runs first, so the ViewModel can clear the request and the dialog never
 * opens twice, even across rotation.
 */
@Composable
fun ConsentEffect(
    request: ConsentRequest?,
    onLaunched: () -> Unit,
    onResult: (granted: Boolean) -> Unit,
) {
    val currentOnResult by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        currentOnResult(it.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(request) {
        if (request != null) {
            onLaunched()
            launcher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }
    }
}
