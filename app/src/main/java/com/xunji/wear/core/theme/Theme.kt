package com.xunji.wear.core.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.dynamicColorScheme
import com.xunji.wear.R

private fun resolveWatchColorScheme(): ColorScheme {
    // 系统未启用动态配色时保留现有冰蓝后备主题。
    return ColorScheme(
        primary = Color(0xFFC5DCFF),
        primaryDim = Color(0xFF8BAEFF),
        primaryContainer = Color(0xFF22324A),
        onPrimary = Color(0xFF0B1E38),
        onPrimaryContainer = Color(0xFFC5DCFF),
        secondary = Color(0xFF8BAEFF),
        secondaryDim = Color(0xFF8BAEFF),
        secondaryContainer = Color(0xFF22324A),
        onSecondary = Color(0xFF0B1E38),
        onSecondaryContainer = Color(0xFFC5DCFF),
        tertiary = Color(0xFF8BAEFF),
        tertiaryDim = Color(0xFF8BAEFF),
        tertiaryContainer = Color(0xFF22324A),
        onTertiary = Color(0xFF0B1E38),
        onTertiaryContainer = Color(0xFFC5DCFF),
        surfaceContainerLow = Color(0xFF141618),
        surfaceContainer = Color(0xFF1B1D1F),
        surfaceContainerHigh = Color(0xFF26292C),
        onSurface = Color(0xFFF2F4F7),
        onSurfaceVariant = Color(0xFFA9B1BE),
        background = Color.Black,
        onBackground = Color(0xFFF2F4F7),
        outline = Color(0xFF7A8491),
        outlineVariant = Color(0xFF414952),
        error = Color(0xFFFF7A7A),
        errorDim = Color(0xFFFF7A7A),
        errorContainer = Color(0xFF4A2025),
        onError = Color(0xFF3D090F),
        onErrorContainer = Color(0xFFFFDADB)
    )
}

@Composable
fun XunjiWearTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val colorScheme = remember(context, configuration) {
        dynamicColorScheme(context) ?: resolveWatchColorScheme()
    }

    MaterialTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun XunjiLauncherIconPreview() {
    Row(
        modifier = Modifier
            .background(Color.Black)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Exact Wear OS adaptive circular crop (72dp viewport over 108dp layers)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_background),
                contentDescription = null,
                modifier = Modifier.requiredSize(108.dp)
            )
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "训记应用图标",
                modifier = Modifier.requiredSize(108.dp)
            )
        }
        // Monochrome themed preview (Watch dynamic color tinted)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Color(0xFF1F3728)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = "训记单色图标",
                colorFilter = ColorFilter.tint(Color(0xFFA6F2C2)),
                modifier = Modifier.requiredSize(108.dp)
            )
        }
    }
}
