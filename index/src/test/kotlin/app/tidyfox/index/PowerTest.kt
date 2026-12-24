package app.tidyfox.index

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import app.tidyfox.core.common.isPluggedIn
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PowerTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Suppress("DEPRECATION") // The only way to set the battery state a test sees.
    private fun plug(type: Int) = context.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_PLUGGED, type))

    @Test
    fun followsThePlugAtOnce() {
        plug(BatteryManager.BATTERY_PLUGGED_AC)
        assertThat(context.isPluggedIn()).isTrue()

        plug(0)
        assertThat(context.isPluggedIn()).isFalse()
    }
}
