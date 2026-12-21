package app.tidyfox.core.common

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File

/** The root folders of the phone's shared storage volumes: internal storage, plus SD cards and USB drives. */
interface StorageRoots {

    /** Every mounted volume's root folder, the primary (internal) volume first. */
    fun volumes(): List<File>

    /** The volume [path] lives on, or null when it is on none of them (a system folder, say). */
    fun volumeOf(path: String): File? {
        val target = path.withSlashes()
        return volumes()
            .filter { val root = it.path.withSlashes(); target == root || target.startsWith("$root/") }
            .maxByOrNull { it.path.length }
    }
}

internal class AndroidStorageRoots(private val context: Context) : StorageRoots {

    override fun volumes(): List<File> {
        val manager = context.getSystemService(StorageManager::class.java)
        return manager.storageVolumes
            .filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
            .sortedByDescending { it.isPrimary }
            .mapNotNull { it.directory }
    }
}

/** Compares paths with "/" whatever the platform; a no-op on Android, where it is the separator already. */
fun String.withSlashes(): String = replace(File.separatorChar, '/')
