package com.remoteconnect.aiide.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BrandBlue = Color(0xFF1A73E8)
val StatusGreen = Color(0xFF188038)
val StatusGreenBg = Color(0xFFE6F4EA)
val StatusGray = Color(0xFF5F6368)
val StatusGrayBg = Color(0xFFF1F3F4)
val StatusAmber = Color(0xFFB06000)
val StatusAmberBg = Color(0xFFFEF7E0)
val CanvasBg = Color(0xFFF8F9FA)
val CardBorder = Color(0xFFDADCE0)

private val RemoteLightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    background = CanvasBg,
    surface = Color.White,
    onSurface = Color(0xFF202124),
    surfaceVariant = Color(0xFFF1F3F4),
    onSurfaceVariant = Color(0xFF5F6368),
    outline = CardBorder,
)

@Composable
fun RemoteConnectTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RemoteLightColors,
        content = content,
    )
}
