package app.tidyfox.photos.scan

import app.tidyfox.core.model.photo.Bucket
import app.tidyfox.core.model.photo.MediaType
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class MediaRowTest {

    private val cameraPhoto = MediaRow(
        volumeName = "external_primary",
        id = 42,
        mediaStoreType = MediaRow.MEDIA_TYPE_IMAGE,
        relativePath = "DCIM/Camera/",
        displayName = "IMG_20261220_101500.jpg",
        mimeType = "image/jpeg",
        sizeBytes = 3_500_000,
        dateAddedSeconds = 1_797_000_000,
        dateModifiedSeconds = 1_797_000_100,
        dateTakenMillis = 1_796_999_999_500,
        width = 4000,
        height = 3000,
        isFavorite = 1,
        isTrashed = 0,
    )

    @Test
    fun completeImageRowMapsFieldByField() {
        val item = cameraPhoto.toMediaItem()!!

        assertThat(item.id).isEqualTo(42)
        assertThat(item.uri).isEqualTo("content://media/external_primary/images/media/42")
        assertThat(item.relativePath).isEqualTo("DCIM/Camera/")
        assertThat(item.displayName).isEqualTo("IMG_20261220_101500.jpg")
        assertThat(item.type).isEqualTo(MediaType.IMAGE)
        assertThat(item.sizeBytes).isEqualTo(3_500_000)
        assertThat(item.dateAdded).isEqualTo(Instant.ofEpochSecond(1_797_000_000))
        assertThat(item.dateModified).isEqualTo(Instant.ofEpochSecond(1_797_000_100))
        assertThat(item.dateTaken).isEqualTo(Instant.ofEpochMilli(1_796_999_999_500))
        assertThat(item.width).isEqualTo(4000)
        assertThat(item.height).isEqualTo(3000)
        assertThat(item.bucket).isEqualTo(Bucket.CAMERA)
        assertThat(item.isFavorite).isTrue()
        assertThat(item.isTrashed).isFalse()
    }

    @Test
    fun videoRowsUseTheVideoCollectionUri() {
        val item = cameraPhoto.copy(mediaStoreType = MediaRow.MEDIA_TYPE_VIDEO, mimeType = "video/mp4").toMediaItem()!!

        assertThat(item.uri).isEqualTo("content://media/external_primary/video/media/42")
        assertThat(item.type).isEqualTo(MediaType.VIDEO)
    }

    @Test
    fun sdCardRowsUseTheirVolumeInTheUri() {
        val item = cameraPhoto.copy(volumeName = "1a2b-3c4d").toMediaItem()!!

        assertThat(item.uri).isEqualTo("content://media/1a2b-3c4d/images/media/42")
    }

    @Test
    fun rowsThatAreNotImagesOrVideosAreSkipped() {
        assertThat(cameraPhoto.copy(mediaStoreType = 2).toMediaItem()).isNull() // audio
        assertThat(cameraPhoto.copy(mediaStoreType = 0).toMediaItem()).isNull() // other file
    }

    @Test
    fun missingValuesGetSafeDefaults() {
        val item = cameraPhoto.copy(
            relativePath = null,
            displayName = null,
            mimeType = null,
            sizeBytes = null,
            dateModifiedSeconds = null,
            dateTakenMillis = null,
            width = null,
            height = null,
            isFavorite = null,
            isTrashed = null,
        ).toMediaItem()!!

        assertThat(item.relativePath).isEmpty()
        assertThat(item.bucket).isEqualTo(Bucket.OTHER)
        assertThat(item.displayName).isEmpty()
        assertThat(item.mimeType).isEqualTo("image/*")
        assertThat(item.type).isEqualTo(MediaType.IMAGE)
        assertThat(item.sizeBytes).isEqualTo(0)
        assertThat(item.dateModified).isEqualTo(item.dateAdded)
        assertThat(item.dateTaken).isNull()
        assertThat(item.width).isNull()
        assertThat(item.height).isNull()
        assertThat(item.isFavorite).isFalse()
        assertThat(item.isTrashed).isFalse()
    }

    @Test
    fun zeroAndNegativeValuesMeanUnknown() {
        val item = cameraPhoto.copy(sizeBytes = -1, dateTakenMillis = 0, width = 0, height = 0, mimeType = " ")
            .toMediaItem()!!

        assertThat(item.sizeBytes).isEqualTo(0)
        assertThat(item.dateTaken).isNull()
        assertThat(item.width).isNull()
        assertThat(item.height).isNull()
        assertThat(item.mimeType).isEqualTo("image/*")
    }

    @Test
    fun trashedFlagIsRead() {
        assertThat(cameraPhoto.copy(isTrashed = 1).toMediaItem()!!.isTrashed).isTrue()
    }

    @Test
    fun bucketComesFromThePath() {
        val item = cameraPhoto.copy(relativePath = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/")
            .toMediaItem()!!

        assertThat(item.bucket).isEqualTo(Bucket.WHATSAPP)
    }
}
