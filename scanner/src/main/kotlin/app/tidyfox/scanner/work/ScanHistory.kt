package app.tidyfox.scanner.work

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.tidyfox.scanner.FileScanResult
import app.tidyfox.scanner.access.FileAccess
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.time.Duration
import java.time.Instant

/** The last scan's result, kept in a small preferences file. Counts and times only, never file names. */
internal class ScanHistory(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(result: FileScanResult) = prefs.edit {
        putString(KEY_ACCESS, result.access.name)
        putInt(KEY_SEEN, result.filesSeen)
        putInt(KEY_ADDED, result.added)
        putInt(KEY_CHANGED, result.changed)
        putInt(KEY_REMOVED, result.removed)
        putLong(KEY_FINISHED, result.finishedAt.toEpochMilli())
        putLong(KEY_DURATION, result.duration.toMillis())
    }

    fun last(): FileScanResult? {
        if (!prefs.contains(KEY_FINISHED)) return null
        return FileScanResult(
            access = FileAccess.entries.firstOrNull { it.name == prefs.getString(KEY_ACCESS, null) } ?: FileAccess.NONE,
            filesSeen = prefs.getInt(KEY_SEEN, 0),
            added = prefs.getInt(KEY_ADDED, 0),
            changed = prefs.getInt(KEY_CHANGED, 0),
            removed = prefs.getInt(KEY_REMOVED, 0),
            finishedAt = Instant.ofEpochMilli(prefs.getLong(KEY_FINISHED, 0)),
            duration = Duration.ofMillis(prefs.getLong(KEY_DURATION, 0)),
        )
    }

    fun observe(): Flow<FileScanResult?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(last()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(last())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private companion object {
        const val PREFS_NAME = "file_scan"
        const val KEY_ACCESS = "access"
        const val KEY_SEEN = "files_seen"
        const val KEY_ADDED = "added"
        const val KEY_CHANGED = "changed"
        const val KEY_REMOVED = "removed"
        const val KEY_FINISHED = "finished_at"
        const val KEY_DURATION = "duration_ms"
    }
}
