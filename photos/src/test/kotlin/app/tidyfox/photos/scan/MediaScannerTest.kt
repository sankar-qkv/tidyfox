package app.tidyfox.photos.scan

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Duration

class MediaScannerTest {

    private val dispatcher = StandardTestDispatcher()
    private val source = FakeMediaSource().apply { addVolume(PRIMARY) }
    private val index = InMemoryMediaIndex()
    private val clock = MutableClock()

    private fun scanner(pageSize: Int = 500) = MediaScanner(source, index, clock, dispatcher, pageSize)

    private fun runScannerTest(block: suspend TestScope.() -> Unit) = runTest(dispatcher) { block() }

    @Test
    fun firstScanIsFullAndIndexesEverything() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }

        val result = scanner().scan()

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(result.filesUpdated).isEqualTo(3)
        assertThat(index.items.keys).containsExactly(1L, 2L, 3L)
        val state = index.states.getValue(PRIMARY)
        assertThat(state.lastGeneration).isEqualTo(3)
        assertThat(state.mediaStoreVersion).isEqualTo("v1")
        assertThat(state.lastFullScanAt).isEqualTo(clock.now)
    }

    @Test
    fun rescanWithNoChangesIsIncrementalAndReadsNothing() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()
        source.pagesRead.clear()

        val result = scanner.scan()

        assertThat(result.mode).isEqualTo(ScanMode.INCREMENTAL)
        assertThat(result.filesUpdated).isEqualTo(0)
        assertThat(source.pagesRead).isEmpty()
    }

    @Test
    fun incrementalScanPicksUpNewAndEditedFilesOnly() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()

        source.put(PRIMARY, testMedia(4))
        source.put(PRIMARY, testMedia(2, displayName = "renamed.jpg"))
        val result = scanner.scan()

        assertThat(result.mode).isEqualTo(ScanMode.INCREMENTAL)
        assertThat(result.filesUpdated).isEqualTo(2)
        assertThat(index.items.keys).containsExactly(1L, 2L, 3L, 4L)
        assertThat(index.items.getValue(2).displayName).isEqualTo("renamed.jpg")
        assertThat(index.states.getValue(PRIMARY).lastGeneration).isEqualTo(5)
    }

    @Test
    fun incrementalScanKeepsTheLastFullScanTime() = runScannerTest {
        source.put(PRIMARY, testMedia(1))
        val scanner = scanner()
        scanner.scan()
        val fullScanAt = clock.now

        clock.advance(Duration.ofHours(1))
        scanner.scan()

        assertThat(index.states.getValue(PRIMARY).lastFullScanAt).isEqualTo(fullScanAt)
    }

    @Test
    fun deletedFilesStayUntilTheDailyFullScanThenAreRemoved() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()
        source.delete(PRIMARY, 2)

        clock.advance(Duration.ofHours(23))
        val incremental = scanner.scan()
        assertThat(incremental.mode).isEqualTo(ScanMode.INCREMENTAL)
        assertThat(index.items.keys).contains(2L)

        clock.advance(Duration.ofHours(1))
        val full = scanner.scan()
        assertThat(full.mode).isEqualTo(ScanMode.FULL)
        assertThat(full.filesRemoved).isEqualTo(1)
        assertThat(index.items.keys).containsExactly(1L, 3L)
    }

    @Test
    fun forcedScanIsFullAndRemovesDeletedFiles() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()
        source.delete(PRIMARY, 3)

        val result = scanner.scan(forceFull = true)

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(index.items.keys).containsExactly(1L, 2L)
    }

    @Test
    fun mediaStoreVersionChangeForcesAFullScan() = runScannerTest {
        (1L..3L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()

        source.resetMediaStore(PRIMARY, newVersion = "v2")
        val result = scanner.scan()

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(index.states.getValue(PRIMARY).mediaStoreVersion).isEqualTo("v2")
        assertThat(index.items.keys).containsExactly(1L, 2L, 3L)
    }

    @Test
    fun generationGoingBackwardsForcesAFullScan() = runScannerTest {
        (1L..5L).forEach { source.put(PRIMARY, testMedia(it)) }
        val scanner = scanner()
        scanner.scan()

        // Same version string but a smaller generation (3 < 5): the saved one cannot be trusted.
        source.delete(PRIMARY, 5)
        source.delete(PRIMARY, 4)
        source.resetMediaStore(PRIMARY, newVersion = "v1")
        val result = scanner.scan()

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(index.items.keys).containsExactly(1L, 2L, 3L)
    }

    @Test
    fun aNewVolumeForcesAFullScanAndIsIndexed() = runScannerTest {
        source.put(PRIMARY, testMedia(1))
        val scanner = scanner()
        scanner.scan()

        source.addVolume(SD_CARD)
        source.put(SD_CARD, testMedia(100))
        val result = scanner.scan()

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(index.items.keys).containsExactly(1L, 100L)
        assertThat(index.states.keys).containsExactly(PRIMARY, SD_CARD)
    }

    @Test
    fun filesOnARemovedVolumeAreDroppedOnTheNextFullScan() = runScannerTest {
        source.addVolume(SD_CARD)
        source.put(PRIMARY, testMedia(1))
        source.put(SD_CARD, testMedia(100))
        val scanner = scanner()
        scanner.scan()

        source.removeVolume(SD_CARD)
        scanner.scan(forceFull = true)

        assertThat(index.items.keys).containsExactly(1L)
    }

    @Test
    fun largeLibrariesAreReadInPages() = runScannerTest {
        (1L..1_234L).forEach { source.put(PRIMARY, testMedia(it)) }

        val result = scanner(pageSize = 500).scan()

        assertThat(result.filesUpdated).isEqualTo(1_234)
        assertThat(source.pagesRead.map { it.size }).containsExactly(500, 500, 234).inOrder()
        assertThat(index.items).hasSize(1_234)
    }

    @Test
    fun emptyPhoneScansCleanly() = runScannerTest {
        val result = scanner().scan()

        assertThat(result.mode).isEqualTo(ScanMode.FULL)
        assertThat(result.filesUpdated).isEqualTo(0)
        assertThat(index.items).isEmpty()
    }

    private companion object {
        const val PRIMARY = "external_primary"
        const val SD_CARD = "1a2b-3c4d"
    }
}
