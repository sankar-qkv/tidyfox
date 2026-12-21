package app.tidyfox.ui.photos.overview

import app.cash.turbine.test
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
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
class PhotoOverviewViewModelTest {

    private val index = FakeMediaIndex()
    private val scheduler = FakePhotoScanScheduler()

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
        PhotoOverviewViewModel(index, scheduler).uiState // subscribe lazily; the query is built up front
        assertThat(index.lastLargestLimit).isEqualTo(20)
    }

    @Test
    fun movesFromFirstScanToOverviewAsTheIndexFills() = runTest {
        val viewModel = PhotoOverviewViewModel(index, scheduler)

        viewModel.uiState.test {
            // The initial Loading value may be conflated away before the first query answers.
            var first = awaitItem()
            if (first == PhotoOverviewUiState.Loading) first = awaitItem()
            assertThat(first).isEqualTo(PhotoOverviewUiState.Empty)

            scheduler.scanning.value = true
            assertThat(awaitItem()).isEqualTo(PhotoOverviewUiState.FirstScan)

            index.bucketTotals.value = listOf(BucketTotal(Bucket.CAMERA, 1, 1_000))
            val overview = awaitItem() as PhotoOverviewUiState.Overview
            assertThat(overview.totalBytes).isEqualTo(1_000)
            assertThat(overview.isScanning).isTrue()

            scheduler.scanning.value = false
            assertThat((awaitItem() as PhotoOverviewUiState.Overview).isScanning).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
