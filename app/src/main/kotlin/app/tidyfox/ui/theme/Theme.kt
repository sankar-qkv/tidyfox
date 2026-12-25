package app.tidyfox.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** The violet of late dusk, and the lamp orange that marks files. */
object Dusk {
    val Field = Color(0xFF40325C)
    val Deep = Color(0xFF281D3E)
    val Glow = Color(0xFF644F88)
    val Lit = Color(0xFFFFB36B)
    val Ink = Color(0xFF211834)
}

private val LightColors = lightColorScheme(
    primary = Dusk.Field,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4DCF3),
    onPrimaryContainer = Dusk.Ink,
    secondary = Color(0xFF695F7B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEEAF5),
    onSecondaryContainer = Dusk.Ink,
    tertiary = Color(0xFF8F4C00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE0C4),
    onTertiaryContainer = Color(0xFF3A1D00),
    background = Color.White,
    onBackground = Dusk.Ink,
    surface = Color.White,
    onSurface = Dusk.Ink,
    surfaceVariant = Color(0xFFEEEAF5),
    onSurfaceVariant = Color(0xFF695F7B),
    outline = Color(0xFF857B98),
    outlineVariant = Color(0xFFE7E2EE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8F6FB),
    surfaceContainer = Color(0xFFF5F2F9),
    surfaceContainerHigh = Color(0xFFF1EDF7),
    surfaceContainerHighest = Color(0xFFEEEAF5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFCDB9F5),
    onPrimary = Dusk.Ink,
    primaryContainer = Color(0xFF4F3F70),
    onPrimaryContainer = Color(0xFFF0E9FF),
    secondary = Color(0xFFC4B8D8),
    onSecondary = Dusk.Ink,
    secondaryContainer = Color(0xFF3A2E52),
    onSecondaryContainer = Color(0xFFF0E9FF),
    tertiary = Dusk.Lit,
    onTertiary = Dusk.Ink,
    tertiaryContainer = Color(0xFF5E3A12),
    onTertiaryContainer = Color(0xFFFFE0C4),
    background = Color(0xFF1A1325),
    onBackground = Color(0xFFEFE9F7),
    surface = Color(0xFF1A1325),
    onSurface = Color(0xFFEFE9F7),
    surfaceVariant = Color(0xFF2E2442),
    onSurfaceVariant = Color(0xFFB9AECB),
    outline = Color(0xFF8A7FA0),
    outlineVariant = Color(0xFF3A3050),
    surfaceContainerLowest = Color(0xFF150F1F),
    surfaceContainerLow = Color(0xFF20182D),
    surfaceContainer = Color(0xFF251C34),
    surfaceContainerHigh = Color(0xFF2C223E),
    surfaceContainerHighest = Color(0xFF342949),
)

/** For what lies directly on the violet, the same by day and by night. */
private val OnDuskColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Dusk.Ink,
    secondaryContainer = Color(0x24FFFFFF),
    onSecondaryContainer = Color.White,
    tertiary = Dusk.Lit,
    onTertiary = Dusk.Ink,
    background = Dusk.Field,
    onBackground = Color.White,
    surface = Dusk.Field,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xD9FFFFFF),
    outline = Color(0x99FFFFFF),
    surfaceContainerHigh = Color(0x24FFFFFF),
    surfaceContainerHighest = Color(0x24FFFFFF),
)

/** App theme: the dusk palette, or the wallpaper's colors with [dynamicColor] on Android 12 and later. */
@Composable
fun TidyfoxTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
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
    MaterialTheme(colorScheme = colorScheme, typography = TidyfoxTypography, content = content)
}

/** White text and controls, for content placed on the violet. */
@Composable
fun OnDuskTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OnDuskColors, typography = TidyfoxTypography) {
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
}
