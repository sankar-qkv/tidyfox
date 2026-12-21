package app.tidyfox.ui.photos

import app.tidyfox.photos.scan.access.MediaAccess
import app.tidyfox.photos.scan.work.PhotoScanScheduler
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Test

class PhotoAccessViewModelTest {

    private var currentAccess = MediaAccess.DENIED
    private val scanRequests = mutableListOf<Boolean>()

    private fun viewModel() = PhotoAccessViewModel(
        accessChecker = { currentAccess },
        scanScheduler = object : PhotoScanScheduler {
            override val isScanning: Flow<Boolean> = flowOf(false)
            override fun scanNow(forceFull: Boolean) {
                scanRequests += forceFull
            }
        },
    )

    @Test
    fun startsWithTheCurrentAccess() {
        currentAccess = MediaAccess.PARTIAL
        assertThat(viewModel().access.value).isEqualTo(MediaAccess.PARTIAL)
    }

    @Test
    fun noScanWhileAccessIsDenied() {
        val vm = viewModel()

        vm.onAppStarted()
        vm.onAccessMaybeChanged()

        assertThat(scanRequests).isEmpty()
    }

    @Test
    fun scansEachTimeTheAppStartsWithAccess() {
        currentAccess = MediaAccess.FULL
        val vm = viewModel()

        vm.onAppStarted()
        vm.onAppStarted()

        assertThat(scanRequests).hasSize(2)
    }

    @Test
    fun grantingAccessUpdatesStateAndStartsAScan() {
        val vm = viewModel()

        currentAccess = MediaAccess.FULL
        vm.onAccessMaybeChanged()

        assertThat(vm.access.value).isEqualTo(MediaAccess.FULL)
        assertThat(scanRequests).hasSize(1)
    }

    @Test
    fun widenedAccessStartsAScan() {
        currentAccess = MediaAccess.PARTIAL
        val vm = viewModel()

        currentAccess = MediaAccess.FULL
        vm.onAccessMaybeChanged()

        assertThat(scanRequests).hasSize(1)
    }

    @Test
    fun resumingWithUnchangedAccessDoesNotScanAgain() {
        currentAccess = MediaAccess.FULL
        val vm = viewModel()

        vm.onAccessMaybeChanged()

        assertThat(scanRequests).isEmpty()
    }

    @Test
    fun revokedAccessShowsDeniedWithoutScanning() {
        currentAccess = MediaAccess.FULL
        val vm = viewModel()

        currentAccess = MediaAccess.DENIED
        vm.onAccessMaybeChanged()

        assertThat(vm.access.value).isEqualTo(MediaAccess.DENIED)
        assertThat(scanRequests).isEmpty()
    }

    @Test
    fun theViewModelNeverForcesAFullScanItself() {
        currentAccess = MediaAccess.FULL
        viewModel().onAppStarted()

        assertThat(scanRequests).containsExactly(false)
    }
}
