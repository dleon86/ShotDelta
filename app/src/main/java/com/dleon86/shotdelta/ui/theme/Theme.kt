package com.dleon86.shotdelta.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Material You colors from the phone's wallpaper when available, otherwise a blue scheme. */
@Composable
fun ShotDeltaTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** One color per group, cycling. Chosen to stay distinct on the blue target and on each other. */
val GroupColors = listOf(
    Color(0xFFFFC107), // amber
    Color(0xFF00E676), // green
    Color(0xFFFF4081), // pink
    Color(0xFF00E5FF), // cyan
    Color(0xFFFF6E40), // orange
    Color(0xFFE040FB), // purple
    Color(0xFFFFFFFF), // white
    Color(0xFFC6FF00), // lime
)

fun groupColor(index: Int): Color = GroupColors[(index - 1).mod(GroupColors.size)]
