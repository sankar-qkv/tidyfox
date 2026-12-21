package app.tidyfox.ui.photos.permission

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PermissionPromptTest {

    @Test
    fun beforeAnyRequestAlwaysAsk() {
        // "should show rationale" is false before the first request; it must not mean "blocked".
        assertThat(permissionPrompt(requestedThisSession = false, canAskAgain = false))
            .isEqualTo(PermissionPrompt.ASK)
    }

    @Test
    fun deniedOnceCanAskAgain() {
        assertThat(permissionPrompt(requestedThisSession = true, canAskAgain = true))
            .isEqualTo(PermissionPrompt.ASK)
    }

    @Test
    fun deniedForGoodSendsToSettings() {
        assertThat(permissionPrompt(requestedThisSession = true, canAskAgain = false))
            .isEqualTo(PermissionPrompt.OPEN_SETTINGS)
    }
}
