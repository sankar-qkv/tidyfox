package app.tidyfox.ui.photos.overview

import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaType
import app.tidyfox.core.model.photo.TypeTotal
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PhotoOverviewUiStateTest {

    @Test
    fun emptyIndexWhileScanningIsTheFirstScan() {
        assertThat(buildHomeUiState(emptyList(), emptyList(), emptyList(), isScanning = true))
            .isEqualTo(PhotoOverviewUiState.FirstScan)
    }

    @Test
    fun emptyIndexWithNoScanMeansNoMedia() {
        assertThat(buildHomeUiState(emptyList(), emptyList(), emptyList(), isScanning = false))
            .isEqualTo(PhotoOverviewUiState.Empty)
    }

    @Test
    fun overviewAddsUpBucketsAndKeepsLargestFirst() {
        val state = buildHomeUiState(
            buckets = listOf(
                BucketTotal(Bucket.SCREENSHOTS, fileCount = 10, totalBytes = 100),
                BucketTotal(Bucket.CAMERA, fileCount = 5, totalBytes = 900),
            ),
            types = listOf(
                TypeTotal(MediaType.VIDEO, fileCount = 1, totalBytes = 600),
                TypeTotal(MediaType.IMAGE, fileCount = 14, totalBytes = 400),
            ),
            largest = listOf(testFile(1, 600)),
            isScanning = false,
        ) as PhotoOverviewUiState.Overview

        assertThat(state.totalBytes).isEqualTo(1_000)
        assertThat(state.totalFiles).isEqualTo(15)
        assertThat(state.buckets.map { it.bucket }).containsExactly(Bucket.CAMERA, Bucket.SCREENSHOTS).inOrder()
        assertThat(state.photos).isEqualTo(TypeTotal(MediaType.IMAGE, 14, 400))
        assertThat(state.videos).isEqualTo(TypeTotal(MediaType.VIDEO, 1, 600))
        assertThat(state.largest.map { it.id }).containsExactly(1L)
    }

    @Test
    fun overviewWhileRescanningSaysSo() {
        val state = buildHomeUiState(
            buckets = listOf(BucketTotal(Bucket.CAMERA, 1, 100)),
            types = emptyList(),
            largest = emptyList(),
            isScanning = true,
        )

        assertThat((state as PhotoOverviewUiState.Overview).isScanning).isTrue()
    }

    @Test
    fun missingTypeTotalsAreNull() {
        val state = buildHomeUiState(
            buckets = listOf(BucketTotal(Bucket.CAMERA, 1, 100)),
            types = listOf(TypeTotal(MediaType.IMAGE, 1, 100)),
            largest = emptyList(),
            isScanning = false,
        ) as PhotoOverviewUiState.Overview

        assertThat(state.videos).isNull()
    }

    @Test
    fun emptyBucketsAreLeftOut() {
        val state = buildHomeUiState(
            buckets = listOf(BucketTotal(Bucket.CAMERA, 1, 100), BucketTotal(Bucket.TELEGRAM, 0, 0)),
            types = emptyList(),
            largest = emptyList(),
            isScanning = false,
        ) as PhotoOverviewUiState.Overview

        assertThat(state.buckets.map { it.bucket }).containsExactly(Bucket.CAMERA)
    }

    @Test
    fun bucketShareIsItsFractionOfTheTotal() {
        val camera = BucketTotal(Bucket.CAMERA, 3, 750)
        val state = buildHomeUiState(
            buckets = listOf(camera, BucketTotal(Bucket.OTHER, 1, 250)),
            types = emptyList(),
            largest = emptyList(),
            isScanning = false,
        ) as PhotoOverviewUiState.Overview

        assertThat(state.shareOf(camera)).isWithin(0.0001f).of(0.75f)
    }

    @Test
    fun shareIsZeroWhenEverythingIsEmptyFiles() {
        val zero = BucketTotal(Bucket.CAMERA, 2, 0)
        val state = buildHomeUiState(listOf(zero), emptyList(), emptyList(), isScanning = false) as PhotoOverviewUiState.Overview

        assertThat(state.shareOf(zero)).isEqualTo(0f)
    }
}
