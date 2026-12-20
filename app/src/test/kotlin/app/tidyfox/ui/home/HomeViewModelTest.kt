package app.tidyfox.ui.home

import app.cash.turbine.test
import app.tidyfox.core.model.Bucket
import app.tidyfox.core.model.BucketTotal
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // Dispatchers.setMain / resetMain
class HomeViewModelTest {

    private val index = FakeMediaIndex()
    private val scheduler = FakeScanScheduler()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun asksForTheTwentyLargestFiles() {
        HomeViewModel(index, scheduler).uiState // subscribe lazily; the query is built up front
        assertThat(index.lastLargestLimit).isEqualTo(20)
    }

    @Test
    fun movesFromFirstScanToOverviewAsTheIndexFills() = runTest {
        val viewModel = HomeViewModel(index, scheduler)

        viewModel.uiState.test {
            // The initial Loading value may be conflated away before the first query answers.
            var first = awaitItem()
            if (first == HomeUiState.Loading) first = awaitItem()
            assertThat(first).isEqualTo(HomeUiState.Empty)

            scheduler.scanning.value = true
            assertThat(awaitItem()).isEqualTo(HomeUiState.FirstScan)

            index.bucketTotals.value = listOf(BucketTotal(Bucket.CAMERA, 1, 1_000))
            val overview = awaitItem() as HomeUiState.Overview
            assertThat(overview.totalBytes).isEqualTo(1_000)
            assertThat(overview.isScanning).isTrue()

            scheduler.scanning.value = false
            assertThat((awaitItem() as HomeUiState.Overview).isScanning).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
