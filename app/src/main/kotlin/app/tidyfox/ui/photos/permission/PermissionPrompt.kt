package app.tidyfox.ui.photos.permission

/** What the permission screen offers while access is denied. */
enum class PermissionPrompt {
    /** Show the explanation and an "Allow access" button that opens the system prompt. */
    ASK,

    /** The system will not show its prompt again; send the user to Settings instead. */
    OPEN_SETTINGS,
}

/**
 * Android only says the prompt is blocked indirectly: after a request was
 * denied, "should show rationale" is false once the user chose "Don't ask
 * again" (or denied twice). Before any request this session it is also
 * false, so it means nothing until we have asked.
 */
fun permissionPrompt(requestedThisSession: Boolean, canAskAgain: Boolean): PermissionPrompt =
    if (requestedThisSession && !canAskAgain) PermissionPrompt.OPEN_SETTINGS else PermissionPrompt.ASK
