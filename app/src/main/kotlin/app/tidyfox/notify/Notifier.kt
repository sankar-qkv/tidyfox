package app.tidyfox.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.tidyfox.MainActivity
import app.tidyfox.R
import app.tidyfox.core.db.NotedFile
import app.tidyfox.settings.AppSettings
import app.tidyfox.ui.downloads.KeepFor
import app.tidyfox.ui.downloads.suggestedName

/** Asks and reminds through notifications. It never changes a file, and neither do its buttons. */
interface Notifier {

    /** Asks about every new file still waiting for an answer. */
    fun askAboutNew(files: List<NotedFile>)

    /** Says that files reached their day. Returns false if the user does not want that. */
    fun remindDue(count: Int): Boolean

    fun clearNew()

    fun clearDue()
}

/** The screen a notification leads to. */
enum class OpenRequest { NEW_FILES, KEEP_UNTIL }

internal class AndroidNotifier(private val context: Context, private val settings: AppSettings) : Notifier {

    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun askAboutNew(files: List<NotedFile>) {
        if (files.isEmpty()) return clearNew()
        if (!settings.current.value.askAboutNew || !manager.areNotificationsEnabled()) return
        val single = files.singleOrNull()
        val builder = builder(CHANNEL_NEW, R.string.notify_channel_new, OpenRequest.NEW_FILES)
        if (single == null) {
            builder.setContentTitle(context.resources.getQuantityString(R.plurals.notify_new_title, files.size, files.size))
                .setContentText(context.getString(R.string.notify_new_many_body))
        } else {
            val file = single.item.file
            val better = if (single.keepsName) null else single.item.suggestedName()
            val question = context.getString(R.string.keep_question)
            val text = if (better == null) question else context.getString(R.string.notify_new_better_name, better) + "\n" + question
            builder.setContentTitle(file.name).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .addAction(0, context.getString(R.string.keep_1_month), keepIntent(file.id, KeepFor.ONE_MONTH))
                .addAction(0, context.getString(R.string.keep_6_months), keepIntent(file.id, KeepFor.SIX_MONTHS))
                .addAction(0, context.getString(R.string.notify_more), openIntent(OpenRequest.NEW_FILES))
        }
        manager.notify(ID_NEW, builder.build())
    }

    override fun remindDue(count: Int): Boolean {
        if (!settings.current.value.remindDue || !manager.areNotificationsEnabled()) return false
        val notification = builder(CHANNEL_DUE, R.string.notify_channel_due, OpenRequest.KEEP_UNTIL)
            .setContentTitle(context.resources.getQuantityString(R.plurals.notify_due_title, count, count))
            .setContentText(context.getString(R.string.notify_due_body))
            .build()
        manager.notify(ID_DUE, notification)
        return true
    }

    override fun clearNew() = manager.cancel(ID_NEW)

    override fun clearDue() = manager.cancel(ID_DUE)

    private fun builder(channel: String, channelName: Int, opens: OpenRequest): NotificationCompat.Builder {
        manager.createNotificationChannel(NotificationChannel(channel, context.getString(channelName), NotificationManager.IMPORTANCE_DEFAULT))
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            // File names can be private: a locked screen set to hide content shows only the app's name.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openIntent(opens))
            .setAutoCancel(true)
    }

    private fun openIntent(request: OpenRequest): PendingIntent = PendingIntent.getActivity(
        context,
        request.ordinal,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, request.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun keepIntent(fileId: Long, choice: KeepFor): PendingIntent = PendingIntent.getBroadcast(
        context,
        choice.ordinal,
        Intent(context, KeepReceiver::class.java).putExtra(KeepReceiver.EXTRA_FILE_ID, fileId).putExtra(KeepReceiver.EXTRA_CHOICE, choice.name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val CHANNEL_NEW = "new_downloads"
        const val CHANNEL_DUE = "keep_until"
        const val ID_NEW = 1
        const val ID_DUE = 2
    }
}
