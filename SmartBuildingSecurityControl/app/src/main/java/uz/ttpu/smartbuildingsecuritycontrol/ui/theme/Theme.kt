package uz.ttpu.smartbuildingsecuritycontrol.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import uz.ttpu.smartbuildingsecuritycontrol.R

// Кастомный шрифт Roboto Condensed
val RobotoCondensed = FontFamily(
    Font(R.font.roboto_condensed_regular, FontWeight.Normal),
    Font(R.font.roboto_condensed_regular, FontWeight.Bold)
)

val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 32.sp),
    headlineMedium = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 24.sp),
    titleMedium = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 18.sp),
    bodyLarge = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Normal, fontSize = 16.sp),
    bodyMedium = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Normal, fontSize = 14.sp),
    labelLarge = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 14.sp),
    labelSmall = TextStyle(fontFamily = RobotoCondensed, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp)
)

// Палитра, идентичная веб-дэшборду
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFFF4848),
    onPrimary = Color.White,
    background = Color(0xFF0F1117),
    surface = Color(0xFF171A22),
    surfaceVariant = Color(0xFF1D2029),
    onBackground = Color(0xFFF4F1F0),
    onSurface = Color(0xFFF4F1F0),
    onSurfaceVariant = Color(0xFFA5A1A4),
    outline = Color(0xFF2C2D36)
)

// Мягкая светлая тема без ослепляющего белого фона
private val SoftLightColorScheme = lightColorScheme(
    primary = Color(0xFFE03A3A),
    onPrimary = Color.White,
    background = Color(0xFFE4E6EB),
    surface = Color(0xFFEFF0F3),
    surfaceVariant = Color(0xFFE2E4EA),
    onBackground = Color(0xFF181A20),
    onSurface = Color(0xFF181A20),
    onSurfaceVariant = Color(0xFF5A5D68),
    outline = Color(0xFFCFD3DC)
)

val StatusGreen = Color(0xFF22C55E)
val StatusAmber = Color(0xFFF59E0B)

@Composable
fun SmartBuildingTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColorScheme else SoftLightColorScheme
    MaterialTheme(
        colorScheme = colors,
        typography = AppTypography,
        content = content
    )
}