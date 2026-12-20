package app.mybandlock

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Semantic RF instrument tokens derived from Refero Styles Apple (Light: Frost/White/Carbon/Apple Blue)
 * and Apple Watch Ultra (Dark: Absolute Black/Carbon/Polar White/Apple Blue/Battery Green),
 * mapped cleanly into Android Material 3.
 */
@Immutable
internal data class BandTokens(
    val heroBackground: Color,
    val heroBorder: Color,
    val heroTitle: Color,
    val heroSecondary: Color,
    val heroDivider: Color,
    val hairline: Color,
    val signalGreen: Color,
    val signalGreenContainer: Color,
    val warningOrange: Color,
    val warningOrangeContainer: Color,
    val neutralPill: Color,
    val neutralPillText: Color,
    val segmentedTrack: Color,
    val segmentedSelected: Color,
    val segmentedSelectedText: Color,
    val linkBlue: Color
)

private val lightTokens = BandTokens(
    heroBackground = Color(0xFFFFFFFF),
    heroBorder = Color(0xFFE2E2E7),
    heroTitle = Color(0xFF1D1D1F),
    heroSecondary = Color(0xFF6E6E73),
    heroDivider = Color(0xFFEBEBF0),
    hairline = Color(0xFFE5E5EA),
    signalGreen = Color(0xFF0F8A43),
    signalGreenContainer = Color(0xFFE6F6EC),
    warningOrange = Color(0xFFC85400),
    warningOrangeContainer = Color(0xFFFFF1E6),
    neutralPill = Color(0xFFEBEBF0),
    neutralPillText = Color(0xFF1D1D1F),
    segmentedTrack = Color(0xFFEBEBF0),
    segmentedSelected = Color(0xFFFFFFFF),
    segmentedSelectedText = Color(0xFF1D1D1F),
    linkBlue = Color(0xFF0066CC)
)

private val darkTokens = BandTokens(
    heroBackground = Color(0xFF121214),
    heroBorder = Color(0xFF28282C),
    heroTitle = Color(0xFFF5F5F7),
    heroSecondary = Color(0xFF8E8E93),
    heroDivider = Color(0xFF26262A),
    hairline = Color(0xFF26262A),
    signalGreen = Color(0xFF00D959),
    signalGreenContainer = Color(0xFF0A2B18),
    warningOrange = Color(0xFFFF8A2B),
    warningOrangeContainer = Color(0xFF311805),
    neutralPill = Color(0xFF26262A),
    neutralPillText = Color(0xFFF5F5F7),
    segmentedTrack = Color(0xFF1E1E22),
    segmentedSelected = Color(0xFF323237),
    segmentedSelectedText = Color(0xFFF5F5F7),
    linkBlue = Color(0xFF3AA0FF)
)

internal val LocalBandTokens = staticCompositionLocalOf { lightTokens }

private val AppleLightScheme = lightColorScheme(
    primary = Color(0xFF0071E3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE5F1FC),
    onPrimaryContainer = Color(0xFF004C99),
    secondary = Color(0xFF1D1D1F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEBEBF0),
    onSecondaryContainer = Color(0xFF1D1D1F),
    background = Color(0xFFF5F5F7),
    onBackground = Color(0xFF1D1D1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFEBEBF0),
    onSurfaceVariant = Color(0xFF6E6E73),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF9F9FB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEBEBF0),
    surfaceContainerHighest = Color(0xFFE2E2E7),
    outline = Color(0xFFC7C7CC),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFD7261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDECEB),
    onErrorContainer = Color(0xFF9E1B15)
)

private val AppleDarkScheme = darkColorScheme(
    primary = Color(0xFF0071E3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF0D2A4A),
    onPrimaryContainer = Color(0xFF7AC0FF),
    secondary = Color(0xFFF5F5F7),
    onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0xFF26262A),
    onSecondaryContainer = Color(0xFFF5F5F7),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF161618),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF242428),
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF111113),
    surfaceContainer = Color(0xFF161618),
    surfaceContainerHigh = Color(0xFF222226),
    surfaceContainerHighest = Color(0xFF2E2E33),
    outline = Color(0xFF48484D),
    outlineVariant = Color(0xFF26262A),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3A1210),
    onErrorContainer = Color(0xFFFF9E97)
)

private val BandTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.7).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.45).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.25).sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.15).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.15).sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.1.sp
    )
)

private val BandShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
internal fun BandTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) AppleDarkScheme else AppleLightScheme
    val tokens = if (darkTheme) darkTokens else lightTokens
    CompositionLocalProvider(LocalBandTokens provides tokens) {
        MaterialTheme(
            colorScheme = scheme,
            typography = BandTypography,
            shapes = BandShapes,
            content = content
        )
    }
}
