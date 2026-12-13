package ai.grokbot.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val GrokDarkColors = darkColorScheme(
    primary = GrokViolet,
    onPrimary = Color.White,
    primaryContainer = GrokVioletDark,
    onPrimaryContainer = GrokTextPrimary,
    secondary = GrokBlue,
    onSecondary = Color.Black,
    tertiary = GrokGreen,
    background = GrokBlack,
    onBackground = GrokTextPrimary,
    surface = GrokSurface,
    onSurface = GrokTextPrimary,
    surfaceVariant = GrokSurfaceVariant,
    onSurfaceVariant = GrokTextSecondary,
    surfaceContainer = GrokSurfaceElevated,
    surfaceContainerHigh = GrokSurfaceVariant,
    outline = GrokOutline,
    outlineVariant = Color(0xFF232329),
    error = GrokRed,
    onError = Color.Black,
)

private val GrokLightColors = lightColorScheme(
    primary = GrokVioletDark,
    onPrimary = Color.White,
    secondary = GrokBlue,
    background = Color(0xFFF7F7FA),
    onBackground = Color(0xFF131317),
    surface = Color.White,
    onSurface = Color(0xFF131317),
    surfaceVariant = Color(0xFFECECF1),
    onSurfaceVariant = Color(0xFF5B5B66),
    outline = Color(0xFFD6D6DE),
    error = Color(0xFFB3261E),
)

@Composable
fun GrokBotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) GrokDarkColors else GrokLightColors,
        typography = GrokTypography,
        content = content,
    )
}