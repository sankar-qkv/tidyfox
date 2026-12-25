package app.tidyfox.core.model.file

/** Where new files arrive on a phone. Folders are relative to a storage volume, as in [FileItem.folder]. */
object DownloadFolders {
    private val chatApps = listOf("Android/media/", "WhatsApp/", "Telegram/")
    private val downloads = listOf("Download/", "Downloads/")

    /** Folders in a chat app for files the user sent, or that the app hides. */
    private val notReceived = setOf("sent", "private", ".statuses")

    /**
     * True inside a folder that a chat app keeps. The chat finds its files
     * by name there, so a renamed one no longer opens from the chat.
     */
    fun isChatApp(folder: String): Boolean = folder.startsWithAny(chatApps)

    /** True where browsers save files. */
    fun isDownloads(folder: String): Boolean = folder.startsWithAny(downloads)

    /** True where browsers and chat apps save what the user receives. */
    fun receives(folder: String): Boolean = when {
        isDownloads(folder) -> true
        isChatApp(folder) -> folder.lowercase().split('/').none { it in notReceived }
        else -> false
    }

    private fun String.startsWithAny(roots: List<String>) = roots.any { "$this/".startsWith(it, ignoreCase = true) }
}
