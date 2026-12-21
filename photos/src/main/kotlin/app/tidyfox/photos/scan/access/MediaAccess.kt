package app.tidyfox.photos.scan.access

import android.Manifest
import android.annotation.SuppressLint

/** How much of the phone's media Tidyfox may read. */
enum class MediaAccess {
    /** Every photo and video. */
    FULL,

    /** Only the photos and videos the user picked (Android 14+ "Allow limited access"). */
    PARTIAL,

    /** Nothing. */
    DENIED,
}

/**
 * Which runtime permissions to ask for, and what the granted ones add up to,
 * per Android version. Pure logic: the caller supplies `isGranted`, so this
 * is tested on the JVM.
 *
 * InlinedApi is suppressed on purpose: the newer permission names are plain
 * strings, and each is only used on the Android version that has it.
 */
@SuppressLint("InlinedApi")
object MediaPermissions {

    private const val SDK_TIRAMISU = 33 // Android 13: READ_MEDIA_* replace READ_EXTERNAL_STORAGE
    private const val SDK_UPSIDE_DOWN_CAKE = 34 // Android 14: partial photo access

    /** Permissions to pass to the system prompt on this Android version. */
    fun toRequest(sdkInt: Int): List<String> = when {
        sdkInt >= SDK_UPSIDE_DOWN_CAKE -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        sdkInt >= SDK_TIRAMISU -> listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /**
     * The permission whose "should show rationale" flag tells whether the
     * system will still show its prompt.
     */
    fun primary(sdkInt: Int): String = toRequest(sdkInt).first()

    fun accessFor(sdkInt: Int, isGranted: (String) -> Boolean): MediaAccess = when {
        sdkInt >= SDK_TIRAMISU -> when {
            isGranted(Manifest.permission.READ_MEDIA_IMAGES) && isGranted(Manifest.permission.READ_MEDIA_VIDEO) ->
                MediaAccess.FULL
            sdkInt >= SDK_UPSIDE_DOWN_CAKE && isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ->
                MediaAccess.PARTIAL
            else -> MediaAccess.DENIED
        }
        isGranted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.FULL
        else -> MediaAccess.DENIED
    }
}
