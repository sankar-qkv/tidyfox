package app.tidyfox.actions.photos.mediastore

import android.content.IntentSender

/**
 * The two MediaStore calls the executor needs, behind an interface so the
 * executor can be tested without a device.
 */
internal interface MediaStoreGateway {

    /**
     * Android's dialog to move [uris] to the trash, or out of it when [trash]
     * is false. Nothing changes until the user confirms in that dialog.
     */
    fun trashRequest(uris: List<String>, trash: Boolean): IntentSender

    /**
     * Whether each file is in the trash now. A uri missing from the result
     * no longer exists, or is not visible to the app.
     */
    suspend fun trashState(uris: Collection<String>): Map<String, Boolean>
}
