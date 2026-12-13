package ai.grokbot.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val GrokDarkColors = darkColorScheme(
    primary = GrokViolet,
    onPrimary = Color.White,
    primaryContainer = GrokViolet,
    onPrimaryContainer = Color.White,
    secondary = GrokBlue,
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
    outlineVariant = Color(0xFF222226),
    error = GrokRed,
    onError = Color.Black,
)

private val GrokLightColors = lightColorScheme(
    primary = Color(0xFF5B4FC4),
    onPrimary = Color.White,
    secondary = GrokBlue,
    background = Color(0xFFF8F7F5),
    onBackground = Color(0xFF131316),
    surface = Color(0xFFF8F7F5),
    onSurface = Color(0xFF131316),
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