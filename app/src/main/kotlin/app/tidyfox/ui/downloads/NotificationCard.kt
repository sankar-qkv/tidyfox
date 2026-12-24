package app.tidyfox.ui.downloads

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import app.tidyfox.R

/** Offers notifications once. Without them the same questions wait on the home screen. */
@Composable
fun NotificationCard() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(context.shouldOfferNotifications()) }
    if (!visible || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val answered = {
        context.askPrefs().edit { putBoolean(KEY_ANSWERED, true) }
        visible = false
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answered() }
    Card(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.notify_offer_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.notify_offer_body), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { request.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text(stringResource(R.string.notify_offer_allow)) }
                TextButton(onClick = answered) { Text(stringResource(R.string.notify_offer_not_now)) }
            }
        }
    }
}

private fun Context.shouldOfferNotifications(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
        !askPrefs().getBoolean(KEY_ANSWERED, false)

private fun Context.askPrefs() = getSharedPreferences("notifications", Context.MODE_PRIVATE)

private const val KEY_ANSWERED = "offer_answered"
