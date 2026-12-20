package app.tidyfox.ui

import androidx.lifecycle.ViewModel
import app.tidyfox.scanner.access.MediaAccess
import app.tidyfox.scanner.access.MediaAccessChecker
import app.tidyfox.scanner.work.ScanScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/**
 * App-wide state: what media access Tidyfox has, and when to start a scan.
 * A scan starts each time the app comes to the foreground with access, and
 * whenever access changes (granted, widened, or narrowed). The scan worker
 * itself decides whether that scan must be full.
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val accessChecker: MediaAccessChecker,
    private val scanScheduler: ScanScheduler,
) : ViewModel() {

    private val _access = MutableStateFlow(accessChecker.currentAccess())
    val access: StateFlow<MediaAccess> = _access.asStateFlow()

    /** Call when the app comes to the foreground. */
    fun onAppStarted() = refresh(scanEvenIfUnchanged = true)

    /** Call after the permission prompt closes or the user returns from Settings. */
    fun onAccessMaybeChanged() = refresh(scanEvenIfUnchanged = false)

    private fun refresh(scanEvenIfUnchanged: Boolean) {
        val previous = _access.value
        val current = accessChecker.currentAccess()
        _access.value = current
        if (current != MediaAccess.DENIED && (scanEvenIfUnchanged || current != previous)) {
            scanScheduler.scanNow(forceFull = false)
        }
    }
}
