package com.agentpeek.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B0E14)
val SurfaceDark = Color(0xFF151A24)
val SurfaceVariantDark = Color(0xFF1E2636)
val AccentCyan = Color(0xFF38BDF8)
val AccentGreen = Color(0xFF34D399)
val AccentAmber = Color(0xFFFBBF24)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val BorderSubtle = Color(0xFF263042)

private val BedsideColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF082F49),
    secondary = AccentGreen,
    onSecondary = Color(0xFF022C22),
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
)

@Composable
fun AgentPeekTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BedsideColorScheme,
        content = content,
    )
}
