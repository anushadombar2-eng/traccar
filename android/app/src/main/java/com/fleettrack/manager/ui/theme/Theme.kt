package com.fleettrack.manager.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val FleetBlue = Color(0xFF1D4ED8)
val FleetCyan = Color(0xFF0891B2)
val FleetGreen = Color(0xFF16A34A)
val FleetRed = Color(0xFFDC2626)
val FleetAmber = Color(0xFFD97706)
val FleetGray = Color(0xFF94A3B8)
val SurfaceLight = Color(0xFFF6F8FC)

private val LightColors = lightColorScheme(
    primary = FleetBlue,
    onPrimary = Color.White,
    secondary = FleetCyan,
    onSecondary = Color.White,
    background = SurfaceLight,
    surface = Color.White,
    surfaceVariant = Color(0xFFEAF0F8),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD7DFEB),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF93B4FF),
    secondary = Color(0xFF67E8F9),
    background = Color(0xFF0B1120),
    surface = Color(0xFF111A2E),
    surfaceVariant = Color(0xFF1E293B),
)

private val FleetTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

private val FleetShapes = Shapes(
    small = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
)

@Composable
fun FleetTrackTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = FleetTypography,
        shapes = FleetShapes,
        content = content,
    )
}