package app.tidyfox.ui.photos.overview

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.BucketTotal
import app.tidyfox.core.model.photo.MediaType
import app.tidyfox.core.model.photo.TypeTotal
import app.tidyfox.ui.theme.TidyfoxTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhotoOverviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var allowAllClicks = 0
    private var pickClicks = 0
    private var trashClicks = 0

    private fun show(state: PhotoOverviewUiState, limitedAccess: Boolean = false) {
        compose.setContent {
            TidyfoxTheme(dynamicColor = false) {
                PhotoOverviewScreen(
                    state = state,
                    limitedAccess = limitedAccess,
                    onAllowAllClick = { allowAllClicks++ },
                    onPickFilesClick = { pickClicks++ },
                    onTrashClick = { trashClicks++ },
                )
            }
        }
    }

    private val overview = PhotoOverviewUiState.Overview(
        totalBytes = 3_000_000_000,
        totalFiles = 1_234,
        photos = TypeTotal(MediaType.IMAGE, 1_200, 1_000_000_000),
        videos = TypeTotal(MediaType.VIDEO, 34, 2_000_000_000),
        buckets = listOf(
            BucketTotal(Bucket.CAMERA, 1_000, 2_500_000_000),
            BucketTotal(Bucket.WHATSAPP, 234, 500_000_000),
        ),
        largest = listOf(
            testFile(1, 1_500_000_000, name = "VID_holiday.mp4", mimeType = "video/mp4"),
            testFile(2, 4_000_000, name = "IMG_cat.jpg", relativePath = ""),
        ),
        isScanning = false,
    )

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))
    }

    @Test
    fun firstScanExplainsWhatIsHappening() {
        show(PhotoOverviewUiState.FirstScan)

        compose.onNodeWithText("Scanning your photos and videos").assertIsDisplayed()
    }

    @Test
    fun emptyPhoneSaysNothingWasFound() {
        show(PhotoOverviewUiState.Empty)

        compose.onNodeWithText("No photos or videos found").assertIsDisplayed()
    }

    @Test
    fun overviewShowsTotalsBucketsAndLargestFiles() {
        show(overview)

        compose.onNodeWithText("Photos and videos").assertIsDisplayed()
        compose.onNodeWithText("1,234 files").assertIsDisplayed()
        scrollTo("Camera")
        compose.onNodeWithText("Camera").assertIsDisplayed()
        scrollTo("WhatsApp")
        compose.onNodeWithText("WhatsApp").assertIsDisplayed()
        scrollTo("VID_holiday.mp4")
        compose.onNodeWithText("VID_holiday.mp4").assertIsDisplayed()
        compose.onNodeWithText("Video · DCIM/Camera").assertIsDisplayed()
    }

    @Test
    fun fileInTheStorageRootShowsMainStorage() {
        show(overview)

        scrollTo("IMG_cat.jpg")
        compose.onNodeWithText("Main storage").assertIsDisplayed()
    }

    @Test
    fun scanProgressShowsOnlyWhileRescanning() {
        show(overview.copy(isScanning = true))
        compose.onNodeWithTag(TAG_SCAN_PROGRESS).assertIsDisplayed()
    }

    @Test
    fun noScanProgressWhenIdle() {
        show(overview)
        compose.onNodeWithTag(TAG_SCAN_PROGRESS).assertDoesNotExist()
    }

    @Test
    fun limitedAccessCardOffersFullAccess() {
        show(overview, limitedAccess = true)

        compose.onNodeWithText("Allow all").performClick()

        assertThat(allowAllClicks).isEqualTo(1)
    }

    @Test
    fun fullAccessHasNoLimitedCard() {
        show(overview, limitedAccess = false)
        compose.onNodeWithText("Allow all").assertDoesNotExist()
    }

    @Test
    fun trashButtonOpensTrash() {
        show(PhotoOverviewUiState.Empty)

        compose.onNodeWithContentDescription("Trash").performClick()

        assertThat(trashClicks).isEqualTo(1)
    }

    @Test
    fun overviewOffersToCleanUpByHand() {
        show(overview)

        scrollTo("Pick files")
        compose.onNodeWithText("Pick files").performClick()

        assertThat(pickClicks).isEqualTo(1)
    }
}
