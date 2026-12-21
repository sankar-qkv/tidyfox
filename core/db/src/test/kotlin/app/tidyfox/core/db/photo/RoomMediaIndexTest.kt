package app.tidyfox.core.db.photo

import app.tidyfox.core.db.TidyfoxDatabase
import androidx.room.Room
import app.cash.turbine.test
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaType
import app.tidyfox.core.model.photo.ScanState
import app.tidyfox.core.model.photo.TypeTotal
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomMediaIndexTest {

    private lateinit var db: TidyfoxDatabase
    private lateinit var index: MediaIndex

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), TidyfoxDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        index = RoomMediaIndex(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun storedItemReadsBackUnchanged() = runTest {
        val item = testMedia(id = 7, sizeBytes = 2_345, isFavorite = true)

        index.applyScan(upserts = listOf(item))

        assertThat(index.find(7)).isEqualTo(item)
    }

    @Test
    fun itemWithoutOptionalFieldsReadsBackUnchanged() = runTest {
        val item = testMedia(id = 8, dateTaken = null).copy(width = null, height = null)

        index.applyScan(upserts = listOf(item))

        assertThat(index.find(8)).isEqualTo(item)
    }

    @Test
    fun addingTheSameFileTwiceUpdatesInsteadOfDuplicating() = runTest {
        index.applyScan(upserts = listOf(testMedia(id = 1, sizeBytes = 100)))
        index.applyScan(upserts = listOf(testMedia(id = 1, sizeBytes = 999, displayName = "renamed.jpg")))

        assertThat(index.count()).isEqualTo(1)
        val stored = index.find(1)!!
        assertThat(stored.sizeBytes).isEqualTo(999)
        assertThat(stored.displayName).isEqualTo("renamed.jpg")
    }

    @Test
    fun removedFilesAreDeleted() = runTest {
        index.applyScan(upserts = (1L..5L).map { testMedia(id = it) })

        index.applyScan(upserts = emptyList(), removedIds = listOf(2L, 4L))

        assertThat(index.allIds()).containsExactly(1L, 3L, 5L)
    }

    @Test
    fun removingMoreIdsThanSqliteAllowsInOneStatementWorks() = runTest {
        val ids = (1L..2_500L).toList()
        index.applyScan(upserts = ids.map { testMedia(id = it) })

        index.applyScan(upserts = emptyList(), removedIds = ids.drop(1))

        assertThat(index.allIds()).containsExactly(1L)
    }

    @Test
    fun scanStatesAreSavedWithTheBatch() = runTest {
        val primary = ScanState(
            volumeName = "external_primary",
            mediaStoreVersion = "v1",
            lastGeneration = 42,
            lastFullScanAt = Instant.parse("2026-12-20T09:00:00Z"),
        )
        val sdCard = primary.copy(volumeName = "1a2b-3c4d", lastGeneration = 7)

        index.applyScan(upserts = listOf(testMedia(id = 1)), newStates = listOf(primary, sdCard))

        assertThat(index.scanState("external_primary")).isEqualTo(primary)
        assertThat(index.scanState("1a2b-3c4d")).isEqualTo(sdCard)
        assertThat(index.scanState("unknown_volume")).isNull()
    }

    @Test
    fun savingAStateAgainReplacesIt() = runTest {
        val first = ScanState("external_primary", "v1", 42, Instant.EPOCH)
        index.applyScan(upserts = emptyList(), newStates = listOf(first))

        index.applyScan(upserts = emptyList(), newStates = listOf(first.copy(lastGeneration = 99)))

        assertThat(index.scanState("external_primary")?.lastGeneration).isEqualTo(99)
    }

    @Test
    fun bucketTotalsSkipTrashedFilesAndSortLargestFirst() = runTest {
        index.applyScan(
            upserts = listOf(
                testMedia(id = 1, sizeBytes = 100, bucket = Bucket.CAMERA),
                testMedia(id = 2, sizeBytes = 300, bucket = Bucket.CAMERA),
                testMedia(id = 3, sizeBytes = 1_000, bucket = Bucket.WHATSAPP),
                testMedia(id = 4, sizeBytes = 50, bucket = Bucket.SCREENSHOTS),
                testMedia(id = 5, sizeBytes = 9_999, bucket = Bucket.SCREENSHOTS, isTrashed = true),
            ),
        )

        index.observeBucketTotals().test {
            assertThat(awaitItem()).containsExactly(
                BucketTotal(Bucket.WHATSAPP, fileCount = 1, totalBytes = 1_000),
                BucketTotal(Bucket.CAMERA, fileCount = 2, totalBytes = 400),
                BucketTotal(Bucket.SCREENSHOTS, fileCount = 1, totalBytes = 50),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun typeTotalsGroupByMediaType() = runTest {
        index.applyScan(
            upserts = listOf(
                testMedia(id = 1, sizeBytes = 100, mimeType = "image/jpeg"),
                testMedia(id = 2, sizeBytes = 200, mimeType = "image/png"),
                testMedia(id = 3, sizeBytes = 5_000, mimeType = "video/mp4"),
            ),
        )

        index.observeTypeTotals().test {
            assertThat(awaitItem()).containsExactly(
                TypeTotal(MediaType.VIDEO, fileCount = 1, totalBytes = 5_000),
                TypeTotal(MediaType.IMAGE, fileCount = 2, totalBytes = 300),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun largestFilesAreSortedBySizeThenIdAndSkipTrash() = runTest {
        index.applyScan(
            upserts = listOf(
                testMedia(id = 1, sizeBytes = 10),
                testMedia(id = 2, sizeBytes = 500),
                testMedia(id = 3, sizeBytes = 500),
                testMedia(id = 4, sizeBytes = 900, isTrashed = true),
                testMedia(id = 5, sizeBytes = 200),
            ),
        )

        index.observeLargest(limit = 3).test {
            assertThat(awaitItem().map { it.id }).containsExactly(2L, 3L, 5L).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun totalsUpdateLiveWhenTheIndexChanges() = runTest {
        index.observeBucketTotals().test {
            assertThat(awaitItem()).isEmpty()

            index.applyScan(upserts = listOf(testMedia(id = 1, sizeBytes = 100)))

            assertThat(awaitItem()).containsExactly(BucketTotal(Bucket.CAMERA, 1, 100))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun findAllReturnsKnownFilesAndSkipsUnknownOnes() = runTest {
        index.applyScan(upserts = listOf(testMedia(id = 1), testMedia(id = 2)))

        assertThat(index.findAll(listOf(2, 99)).map { it.id }).containsExactly(2L)
    }

    @Test
    fun setTrashedHidesFilesAndRestoringBringsThemBack() = runTest {
        val item = testMedia(id = 1, sizeBytes = 500)
        index.applyScan(upserts = listOf(item))

        index.setTrashed(listOf(1), trashed = true)
        assertThat(index.find(1)?.isTrashed).isTrue()

        index.setTrashed(listOf(1), trashed = false)
        assertThat(index.find(1)).isEqualTo(item)
    }

    @Test
    fun libraryIsNewestFirstAndSkipsTrash() = runTest {
        index.applyScan(
            upserts = listOf(
                testMedia(id = 1, dateTaken = Instant.parse("2026-01-01T00:00:00Z")),
                testMedia(id = 2, dateTaken = Instant.parse("2026-03-01T00:00:00Z")),
                // No capture date: sorts by date added (2026-06-01), so newest.
                testMedia(id = 3, dateTaken = null),
                testMedia(id = 4, isTrashed = true),
            ),
        )

        index.observeLibrary().test {
            assertThat(awaitItem().map { it.id }).containsExactly(3L, 2L, 1L).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
