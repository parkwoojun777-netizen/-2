package app.seethrough.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seethrough.mobile.layers.PartNames.Region

/**
 * Ink on white, plus the tinted correction sheets animators stack on a light table. The tints carry
 * meaning: each marks one region of the character, here and in the launcher icon.
 */
object Sheets {
    val Pink = Color(0xFFFF9FB2)
    val Yellow = Color(0xFFFFE27A)
    val Blue = Color(0xFF8FC1F2)
    val Green = Color(0xFF9AD8A8)

    fun of(region: Region) = when (region) {
        Region.HAIR -> Pink
        Region.FACE -> Yellow
        Region.CLOTHES -> Blue
        Region.EXTRA -> Green
    }
}

private val Ink = Color(0xFF17181D)

private val Light = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    primaryContainer = Sheets.Yellow,
    onPrimaryContainer = Ink,
    secondaryContainer = Sheets.Yellow,
    onSecondaryContainer = Ink,
    background = Color(0xFFF4F5F8),
    onBackground = Ink,
    surface = Color(0xFFF4F5F8),
    onSurface = Ink,
    onSurfaceVariant = Color(0xFF585B6B),
    surfaceVariant = Color(0xFFE7E9EF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE7E9EF),
    outline = Color(0xFF8B8E9E),
    outlineVariant = Color(0xFFDADCE4),
    inverseSurface = Ink,
    inverseOnSurface = Color.White,
    inversePrimary = Sheets.Yellow,
    error = Color(0xFFBF2F26),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF1F2F6),
    onPrimary = Ink,
    primaryContainer = Color(0xFF574C1E),
    onPrimaryContainer = Color(0xFFFFEDB0),
    secondaryContainer = Color(0xFF574C1E),
    onSecondaryContainer = Color(0xFFFFEDB0),
    background = Color(0xFF121317),
    onBackground = Color(0xFFF1F2F6),
    surface = Color(0xFF121317),
    onSurface = Color(0xFFF1F2F6),
    onSurfaceVariant = Color(0xFFA9ACBB),
    surfaceVariant = Color(0xFF2A2C35),
    surfaceContainerLowest = Color(0xFF1C1D23),
    surfaceContainerLow = Color(0xFF1C1D23),
    surfaceContainer = Color(0xFF1C1D23),
    surfaceContainerHigh = Color(0xFF24262E),
    surfaceContainerHighest = Color(0xFF2A2C35),
    outline = Color(0xFF7D8090),
    outlineVariant = Color(0xFF32343E),
    inverseSurface = Color(0xFFF1F2F6),
    inverseOnSurface = Ink,
    inversePrimary = Color(0xFF6B5900),
    error = Color(0xFFFF9288),
    onError = Ink,
)

private fun text(size: Int, line: Int, weight: FontWeight) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, lineBreak = LineBreak.Paragraph)

private val Type = Typography(
    displaySmall = text(34, 42, FontWeight.Bold).copy(letterSpacing = (-0.8).sp, lineBreak = LineBreak.Heading),
    headlineSmall = text(23, 31, FontWeight.Bold).copy(letterSpacing = (-0.4).sp, lineBreak = LineBreak.Heading),
    titleLarge = text(19, 26, FontWeight.Bold).copy(letterSpacing = (-0.3).sp),
    titleMedium = text(16, 23, FontWeight.SemiBold),
    titleSmall = text(14, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 25, FontWeight.Normal),
    bodyMedium = text(14, 21, FontWeight.Normal),
    bodySmall = text(13, 18, FontWeight.Normal),
    labelLarge = text(16, 22, FontWeight.SemiBold),
    labelMedium = text(13, 18, FontWeight.Medium),
    labelSmall = text(12, 16, FontWeight.Medium),
)

@Composable
fun SeeThroughTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Dark else Light,
    typography = Type,
    shapes = Shapes(
        small = RoundedCornerShape(8.dp),
        medium = RoundedCornerShape(12.dp),
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(22.dp),
    ),
    content = content,
)
