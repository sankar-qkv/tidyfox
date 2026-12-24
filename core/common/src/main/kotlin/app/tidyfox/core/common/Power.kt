package app.tidyfox.core.common

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Whether a charger is connected right now. WorkManager can take a minute to
 * notice that it was pulled, so heavy jobs ask for themselves as they go.
 */
fun Context.isPluggedIn(): Boolean {
    val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
}
