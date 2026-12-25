package app.tidyfox.ui

import androidx.lifecycle.ViewModel
import app.tidyfox.scanner.PickedFolder
import app.tidyfox.scanner.access.FileAccess
import app.tidyfox.scanner.access.FileAccessChecker
import app.tidyfox.scanner.work.FileScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide state: how much of storage Tidyfox can see, and when to scan.
 * A scan starts each time the app comes to the foreground with access, and
 * whenever access changes (all-files access granted, or a folder picked).
 */
@HiltViewModel
class AccessViewModel @Inject constructor(
    private val accessChecker: FileAccessChecker,
    private val scanScheduler: FileScanScheduler,
) : ViewModel() {

    private val _access = MutableStateFlow(accessChecker.current())
    val access: StateFlow<FileAccess> = _access.asStateFlow()

    private val _folders = MutableStateFlow(accessChecker.pickedFolders())

    /** The folders to show while there is no access to all files. */
    val folders: StateFlow<List<PickedFolder>> = _folders.asStateFlow()

    /** Call when the app comes to the foreground. */
    fun onAppStarted() {
        refresh(scanEvenIfUnchanged = true)
        if (_access.value != FileAccess.NONE) scanScheduler.scheduleDaily()
    }

    /** Call when the user returns from the all-files access page in Settings. */
    fun onAccessMaybeChanged() = refresh(scanEvenIfUnchanged = false)

    /** The folder picker returned [treeUri]; keep read access to it and scan it. */
    fun onFolderPicked(treeUri: String) {
        accessChecker.addPickedFolder(treeUri)
        refresh(scanEvenIfUnchanged = true)
    }

    /** Gives up read access to a folder; the scan that follows drops its files from the app, not from the phone. */
    fun onFolderRemoved(treeUri: String) {
        accessChecker.removePickedFolder(treeUri)
        refresh(scanEvenIfUnchanged = true)
    }

    private fun refresh(scanEvenIfUnchanged: Boolean) {
        val previous = _access.value
        val current = accessChecker.current()
        _access.value = current
        _folders.value = accessChecker.pickedFolders()
        if (current != FileAccess.NONE && (scanEvenIfUnchanged || current != previous)) scanScheduler.scanNow()
    }
}
