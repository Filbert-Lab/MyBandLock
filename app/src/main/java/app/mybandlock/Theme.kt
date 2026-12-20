package app.mybandlock

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val Pine = Color(0xFF103B38)
internal val Mint = Color(0xFF8CEEC7)

private val day = lightColorScheme(
    primary = Color(0xFF006951), onPrimary = Color.White,
    primaryContainer = Color(0xFFC8F5E3), onPrimaryContainer = Pine,
    background = Color(0xFFF4F7F5), onBackground = Color(0xFF162523),
    surface = Color.White, onSurface = Color(0xFF162523),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF2F7F4),
    onSurfaceVariant = Color(0xFF465A56), outlineVariant = Color(0xFFDDE7E3)
)
private val night = darkColorScheme(
    primary = Mint, onPrimary = Pine,
    primaryContainer = Color(0xFF184F43), onPrimaryContainer = Mint,
    background = Color(0xFF0B1414), onBackground = Color(0xFFE7F2EF),
    surface = Color(0xFF162322), onSurface = Color(0xFFE7F2EF),
    surfaceContainer = Color(0xFF162322), surfaceContainerHigh = Color(0xFF213331),
    onSurfaceVariant = Color(0xFFB4C7C2), outlineVariant = Color(0xFF314643)
)

@Composable
internal fun BandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) night else day, content = content)
}
