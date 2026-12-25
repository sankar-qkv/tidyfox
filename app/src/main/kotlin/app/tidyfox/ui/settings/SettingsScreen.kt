package app.tidyfox.ui.settings

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tidyfox.BuildConfig
import app.tidyfox.R
import app.tidyfox.notify.Notifier
import app.tidyfox.scanner.PickedFolder
import app.tidyfox.settings.AppSettings
import app.tidyfox.settings.Settings
import app.tidyfox.ui.dusk.DuskSheetScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val settings: AppSettings, private val notifier: Notifier) : ViewModel() {
    val current = settings.current

    fun update(new: Settings) {
        settings.update(new)
        // A question that is already showing goes away with its switch.
        if (!new.askAboutNew) notifier.clearNew()
        if (!new.remindDue) notifier.clearDue()
    }
}

/** Which files Tidyfox can see, and the ways to change that. */
data class FolderAccess(
    val allFiles: Boolean,
    val picked: List<PickedFolder>,
    val onAllowAllFiles: () -> Unit,
    val onAdd: () -> Unit,
    val onRemove: (PickedFolder) -> Unit,
)

@Composable
fun SettingsRoute(folders: FolderAccess, onBack: () -> Unit, onTextIndexClick: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.current.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsAllowed by remember { mutableStateOf(context.allowsNotifications()) }
    LifecycleResumeEffect(Unit) {
        notificationsAllowed = context.allowsNotifications()
        onPauseOrDispose {}
    }
    SettingsScreen(
        settings, folders, notificationsAllowed, onBack, viewModel::update,
        onAllowNotifications = {
            context.startActivity(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName))
        },
        onTextIndexClick = if (BuildConfig.DEBUG) onTextIndexClick else null,
    )
}

private fun Context.allowsNotifications() = getSystemService(NotificationManager::class.java).areNotificationsEnabled()

@Composable
fun SettingsScreen(
    settings: Settings,
    folders: FolderAccess,
    notificationsAllowed: Boolean,
    onBack: () -> Unit,
    onChange: (Settings) -> Unit,
    onAllowNotifications: () -> Unit,
    /** Debug builds only. */
    onTextIndexClick: (() -> Unit)? = null,
    hasWallpaperColors: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
) {
    DuskSheetScreen(stringResource(R.string.settings_title), onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 24.dp)) {
            Section(R.string.settings_files)
            Folders(folders)

            Section(R.string.settings_reminders)
            if (!notificationsAllowed) {
                Item(stringResource(R.string.notify_offer_allow), stringResource(R.string.settings_notifications_off), onAllowNotifications)
            }
            Toggle(R.string.notify_channel_new, R.string.settings_new_body, settings.askAboutNew, notificationsAllowed) {
                onChange(settings.copy(askAboutNew = it))
            }
            Toggle(R.string.notify_channel_due, R.string.settings_due_body, settings.remindDue, notificationsAllowed) {
                onChange(settings.copy(remindDue = it))
            }

            if (hasWallpaperColors) {
                Section(R.string.settings_look)
                Toggle(R.string.settings_wallpaper, R.string.settings_wallpaper_body, settings.wallpaperColors) {
                    onChange(settings.copy(wallpaperColors = it))
                }
            }

            Section(R.string.settings_about)
            Item(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), stringResource(R.string.onboarding_point_offline_body))
            if (onTextIndexClick != null) Item(stringResource(R.string.text_index_open), onClick = onTextIndexClick)
        }
    }
}

@Composable
private fun Folders(folders: FolderAccess) {
    if (folders.allFiles) {
        Item(stringResource(R.string.settings_all_files), stringResource(R.string.settings_all_files_body), folders.onAllowAllFiles)
        return
    }
    folders.picked.forEach { folder ->
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(folder.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(vertical = 13.dp))
            // Without the last folder there would be nothing left to show.
            if (folders.picked.size > 1) {
                val label = stringResource(R.string.settings_remove_folder, folder.name)
                TextButton(onClick = { folders.onRemove(folder) }, Modifier.semantics { contentDescription = label }) {
                    Text(stringResource(R.string.settings_remove))
                }
            }
        }
    }
    Item(stringResource(R.string.home_add_folder), onClick = folders.onAdd)
    Item(stringResource(R.string.onboarding_allow_all_files), stringResource(R.string.settings_allow_all_body), folders.onAllowAllFiles)
}

@Composable
private fun Section(title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 6.dp).semantics { heading() },
    )
}

@Composable
private fun Item(title: String, note: String? = null, onClick: (() -> Unit)? = null) {
    val row = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Words(title, note, row.fillMaxWidth().padding(horizontal = 24.dp, vertical = 11.dp))
}

@Composable
private fun Toggle(title: Int, note: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked && enabled, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 24.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Words(stringResource(title), stringResource(note), Modifier.weight(1f))
        Switch(checked && enabled, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun Words(title: String, note: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
