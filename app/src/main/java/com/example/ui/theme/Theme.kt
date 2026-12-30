package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class PdfExtraColors(
    val readerCanvas: Color,
    val badgeColor: Color,
    val badgeContainer: Color,
    val badgeOnContainer: Color,
    val matchHighlight: Color,
    val matchActiveHighlight: Color,
    val matchActiveBorder: Color
)

val LocalPdfExtraColors = staticCompositionLocalOf {
    PdfExtraColors(
        readerCanvas = ReaderCanvasLight,
        badgeColor = EmeraldBadge,
        badgeContainer = EmeraldBadgeContainer,
        badgeOnContainer = EmeraldBadgeOnContainer,
        matchHighlight = SearchMatchYellow,
        matchActiveHighlight = SearchMatchActiveOrange,
        matchActiveBorder = SearchMatchActiveBorder
    )
}

private val LightColorScheme = lightColorScheme(
    primary = VermilionPrimary,
    onPrimary = Color.White,
    primaryContainer = VermilionSoftContainer,
    onPrimaryContainer = VermilionOnContainer,
    secondary = EmeraldBadge,
    onSecondary = Color.White,
    secondaryContainer = EmeraldBadgeContainer,
    onSecondaryContainer = EmeraldBadgeOnContainer,
    tertiary = InkSecondary,
    background = AlabasterBackground,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = VermilionDark,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = CoralPrimaryDark,
    onPrimary = Color(0xFF3E0B08),
    primaryContainer = CoralContainerDark,
    onPrimaryContainer = CoralOnContainerDark,
    secondary = EmeraldBadgeDark,
    onSecondary = Color(0xFF042618),
    secondaryContainer = EmeraldBadgeContainerDark,
    onSecondaryContainer = EmeraldBadgeDark,
    tertiary = ChalkSecondary,
    background = CharcoalBackground,
    onBackground = ChalkPrimary,
    surface = CharcoalSurface,
    onSurface = ChalkPrimary,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = ChalkSecondary,
    outline = CharcoalOutline,
    outlineVariant = CharcoalOutlineVariant,
    error = CoralPrimaryDark,
    onError = Color(0xFF3E0B08)
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PdfReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extraColors = if (darkTheme) {
        PdfExtraColors(
            readerCanvas = ReaderCanvasDark,
            badgeColor = EmeraldBadgeDark,
            badgeContainer = EmeraldBadgeContainerDark,
            badgeOnContainer = EmeraldBadgeDark,
            matchHighlight = SearchMatchYellow,
            matchActiveHighlight = SearchMatchActiveOrange,
            matchActiveBorder = SearchMatchActiveBorder
        )
    } else {
        PdfExtraColors(
            readerCanvas = ReaderCanvasLight,
            badgeColor = EmeraldBadge,
            badgeContainer = EmeraldBadgeContainer,
            badgeOnContainer = EmeraldBadgeOnContainer,
            matchHighlight = SearchMatchYellow,
            matchActiveHighlight = SearchMatchActiveOrange,
            matchActiveBorder = SearchMatchActiveBorder
        )
    }

    CompositionLocalProvider(LocalPdfExtraColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
