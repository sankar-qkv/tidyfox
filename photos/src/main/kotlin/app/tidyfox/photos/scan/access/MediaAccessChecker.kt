package app.tidyfox.photos.scan.access

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/** Reports the media access the app has right now. */
fun interface MediaAccessChecker {
    fun currentAccess(): MediaAccess
}

internal class AndroidMediaAccessChecker(private val context: Context) : MediaAccessChecker {
    override fun currentAccess(): MediaAccess =
        MediaPermissions.accessFor(Build.VERSION.SDK_INT) { permission ->
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }
}
