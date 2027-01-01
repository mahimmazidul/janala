// Janala visual theme: #07070a ink, #e50914 brand, focus rings for TV D-pad, instant press feedback.
package net.janala.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink950 = Color(0xFF07070A)
val Ink900 = Color(0xFF0C0C11)
val Ink850 = Color(0xFF111118)
val Ink800 = Color(0xFF16161F)
val Ink700 = Color(0xFF1F1F2B)
val Brand = Color(0xFFE50914)
val Brand400 = Color(0xFFFF3B45)
val BdGreen = Color(0xFF00A86B)
val Muted = Color(0xFF9A9AA8)

private val Colors = darkColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    secondary = Brand400,
    background = Ink950,
    surface = Ink900,
    surfaceVariant = Ink850,
    onBackground = Color(0xFFF5F5F7),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Muted,
    error = Brand400,
)

private val Type = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
    bodyMedium = TextStyle(fontSize = 13.sp),
    bodySmall = TextStyle(fontSize = 11.sp, color = Muted),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun JanalaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
