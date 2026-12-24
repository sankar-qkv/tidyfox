package app.tidyfox.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.tidyfox.core.common.ApplicationScope
import app.tidyfox.core.db.FileNotes
import app.tidyfox.ui.downloads.KeepFor
import app.tidyfox.ui.downloads.today
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

/** "1 month" or "6 months" on a notification: notes the day, and changes nothing about the file. */
@AndroidEntryPoint
class KeepReceiver : BroadcastReceiver() {

    @Inject lateinit var notes: FileNotes
    @Inject lateinit var notifier: Notifier
    @Inject lateinit var clock: Clock

    @Inject @ApplicationScope
    lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        val fileId = intent.getLongExtra(EXTRA_FILE_ID, -1).takeIf { it >= 0 } ?: return
        val choice = KeepFor.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_CHOICE) } ?: return
        val pending = goAsync()
        scope.launch {
            try {
                notes.keepUntil(fileId, choice.from(clock.today()))
                notifier.clearNew()
            } finally {
                pending.finish()
            }
        }
    }

    internal companion object {
        const val EXTRA_FILE_ID = "file_id"
        const val EXTRA_CHOICE = "choice"
    }
}
