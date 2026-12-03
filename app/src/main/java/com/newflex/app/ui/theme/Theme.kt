package com.newflex.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val NewFlexNavy = Color(0xFF0B1026)
val NewFlexNavyLight = Color(0xFF171E3D)
val NewFlexCyan = Color(0xFF22D3EE)
val NewFlexViolet = Color(0xFF7C3AED)
val NewFlexWhite = Color(0xFFFFFFFF)
val NewFlexText = Color(0xFFE5E7EB)
val NewFlexMuted = Color(0xFF9CA3AF)
val NewFlexGold = Color(0xFFF5C518)
val NewFlexRed = Color(0xFFC8102E)

private val NewFlexColors = darkColorScheme(
    primary = NewFlexCyan,
    onPrimary = NewFlexNavy,
    secondary = NewFlexViolet,
    onSecondary = NewFlexWhite,
    tertiary = NewFlexCyan,
    background = NewFlexNavy,
    onBackground = NewFlexText,
    surface = NewFlexNavyLight,
    onSurface = NewFlexText,
    error = Color(0xFFF87171)
)

@Composable
fun NewFlexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NewFlexColors,
        typography = MaterialTheme.typography.copy(
            headlineLarge = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = NewFlexWhite),
            headlineMedium = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = NewFlexWhite),
            headlineSmall = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NewFlexWhite),
            titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = NewFlexWhite),
            titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = NewFlexWhite),
            bodyLarge = TextStyle(fontSize = 16.sp, color = NewFlexText),
            bodyMedium = TextStyle(fontSize = 14.sp, color = NewFlexText),
            bodySmall = TextStyle(fontSize = 12.sp, color = NewFlexMuted)
        ),
        content = content
    )
}
