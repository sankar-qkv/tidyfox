package app.tidyfox.photos.scan.access

import android.Manifest
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MediaPermissionsTest {

    private fun granted(vararg permissions: String): (String) -> Boolean = { it in permissions }

    @Test
    fun android11And12AskForTheOldStoragePermission() {
        for (sdk in listOf(30, 31, 32)) {
            assertThat(MediaPermissions.toRequest(sdk)).containsExactly(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    @Test
    fun android13AsksForImagesAndVideos() {
        assertThat(MediaPermissions.toRequest(33)).containsExactly(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
    }

    @Test
    fun android14AndLaterAlsoDeclareLimitedAccess() {
        for (sdk in listOf(34, 35, 36, 37)) {
            assertThat(MediaPermissions.toRequest(sdk)).containsExactly(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
        }
    }

    @Test
    fun oldStoragePermissionGivesFullAccessOnAndroid11() {
        assertThat(MediaPermissions.accessFor(30, granted(Manifest.permission.READ_EXTERNAL_STORAGE)))
            .isEqualTo(MediaAccess.FULL)
        assertThat(MediaPermissions.accessFor(30, granted())).isEqualTo(MediaAccess.DENIED)
    }

    @Test
    fun fullAccessNeedsBothImagesAndVideos() {
        val both = granted(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        assertThat(MediaPermissions.accessFor(34, both)).isEqualTo(MediaAccess.FULL)
        assertThat(MediaPermissions.accessFor(34, granted(Manifest.permission.READ_MEDIA_IMAGES)))
            .isEqualTo(MediaAccess.DENIED)
    }

    @Test
    fun limitedSelectionIsPartialAccessOnAndroid14() {
        val selected = granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        assertThat(MediaPermissions.accessFor(34, selected)).isEqualTo(MediaAccess.PARTIAL)
    }

    @Test
    fun theOldPermissionMeansNothingOnAndroid13AndLater() {
        assertThat(MediaPermissions.accessFor(33, granted(Manifest.permission.READ_EXTERNAL_STORAGE)))
            .isEqualTo(MediaAccess.DENIED)
    }

    @Test
    fun primaryPermissionIsTheFirstOneRequested() {
        assertThat(MediaPermissions.primary(30)).isEqualTo(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertThat(MediaPermissions.primary(34)).isEqualTo(Manifest.permission.READ_MEDIA_IMAGES)
    }
}
