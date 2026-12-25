package app.tidyfox.ui

import app.tidyfox.scanner.access.FileAccess
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AccessViewModelTest {

    private val scheduler = FakeFileScanScheduler()

    @Test
    fun withNoAccessNothingIsScanned() {
        val vm = AccessViewModel(FakeFileAccess(FileAccess.NONE), scheduler)

        vm.onAppStarted()

        assertThat(scheduler.scans).isEqualTo(0)
        assertThat(scheduler.dailyScheduled).isEqualTo(0)
    }

    @Test
    fun startingWithAccessScansAndKeepsTheDailyScan() {
        val vm = AccessViewModel(FakeFileAccess(FileAccess.ALL_FILES), scheduler)

        vm.onAppStarted()

        assertThat(scheduler.scans).isEqualTo(1)
        assertThat(scheduler.dailyScheduled).isEqualTo(1)
    }

    @Test
    fun accessGrantedInSettingsTriggersAScanOnReturn() {
        val access = FakeFileAccess(FileAccess.NONE)
        val vm = AccessViewModel(access, scheduler)
        vm.onAccessMaybeChanged()
        assertThat(scheduler.scans).isEqualTo(0)

        access.access = FileAccess.ALL_FILES
        vm.onAccessMaybeChanged()

        assertThat(vm.access.value).isEqualTo(FileAccess.ALL_FILES)
        assertThat(scheduler.scans).isEqualTo(1)
    }

    @Test
    fun aPickedFolderIsKeptAndScanned() {
        val access = FakeFileAccess(FileAccess.NONE)
        val vm = AccessViewModel(access, scheduler)

        vm.onFolderPicked("content://tree/notes")

        assertThat(access.added).containsExactly("content://tree/notes")
        assertThat(vm.access.value).isEqualTo(FileAccess.PICKED_FOLDERS)
        assertThat(scheduler.scans).isEqualTo(1)
    }

    @Test
    fun aRemovedFolderIsLetGoAndTheRestScanned() {
        val access = FakeFileAccess(FileAccess.NONE)
        val vm = AccessViewModel(access, scheduler)
        vm.onFolderPicked("content://tree/bills")
        vm.onFolderPicked("content://tree/travel")

        vm.onFolderRemoved("content://tree/bills")

        assertThat(vm.folders.value.map { it.name }).containsExactly("travel")
        assertThat(scheduler.scans).isEqualTo(3)
    }
}
