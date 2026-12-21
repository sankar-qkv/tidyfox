package app.tidyfox.core.model.photo

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaTypeTest {

    @Test
    fun imageMimeTypes() {
        assertThat(MediaType.fromMimeType("image/jpeg")).isEqualTo(MediaType.IMAGE)
        assertThat(MediaType.fromMimeType("image/heic")).isEqualTo(MediaType.IMAGE)
        assertThat(MediaType.fromMimeType("IMAGE/PNG")).isEqualTo(MediaType.IMAGE)
    }

    @Test
    fun videoMimeTypes() {
        assertThat(MediaType.fromMimeType("video/mp4")).isEqualTo(MediaType.VIDEO)
        assertThat(MediaType.fromMimeType("video/3gpp")).isEqualTo(MediaType.VIDEO)
    }

    @Test
    fun everythingElseIsOther() {
        assertThat(MediaType.fromMimeType("application/pdf")).isEqualTo(MediaType.OTHER)
        assertThat(MediaType.fromMimeType("audio/mpeg")).isEqualTo(MediaType.OTHER)
        assertThat(MediaType.fromMimeType("")).isEqualTo(MediaType.OTHER)
        assertThat(MediaType.fromMimeType(null)).isEqualTo(MediaType.OTHER)
    }

    @Test
    fun mediaItemTypeComesFromMimeType() {
        val item = sampleItem(mimeType = "video/mp4")
        assertThat(item.type).isEqualTo(MediaType.VIDEO)
    }

    private fun sampleItem(mimeType: String) = MediaItem(
        id = 1,
        uri = "content://media/external/video/media/1",
        relativePath = "DCIM/Camera/",
        displayName = "VID_20261220_101500.mp4",
        mimeType = mimeType,
        sizeBytes = 1_000_000,
        dateAdded = java.time.Instant.EPOCH,
        dateModified = java.time.Instant.EPOCH,
        dateTaken = null,
        width = 1920,
        height = 1080,
        bucket = Bucket.CAMERA,
        isFavorite = false,
        isTrashed = false,
    )
}
