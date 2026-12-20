package app.tidyfox.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Fox orange brand palette, used when dynamic color is unavailable (Android 11)
// or turned off.
private val FoxOrange = Color(0xFFB85A00)
private val FoxOrangeLight = Color(0xFFFFB77C)
private val Bark = Color(0xFF725A47)
private val BarkLight = Color(0xFFE2C0A7)

private val LightColors = lightColorScheme(
    primary = FoxOrange,
    onPrimary = Color.White,
    secondary = Bark,
    onSecondary = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = FoxOrangeLight,
    onPrimary = Color(0xFF4C2700),
    secondary = BarkLight,
    onSecondary = Color(0xFF412C1C),
)

/**
 * App theme. Uses the wallpaper-based dynamic color on Android 12+ and the fox
 * palette otherwise.
 */
@Composable
fun TidyfoxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
