package com.rideordie.sidekick.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Night drive colours: deep blue-black, neon pink, teal and sunset orange. */
object Palette {
    val Night = Color(0xFF0B0B14)
    val Panel = Color(0xFF15152A)
    val Panel2 = Color(0xFF20203A)
    val Line = Color(0xFF2E2E4D)
    val Pink = Color(0xFFFF3D8B)
    val Teal = Color(0xFF2CE6D6)
    val Sun = Color(0xFFFFB547)
    val Violet = Color(0xFF9B6BFF)
    val TextHi = Color(0xFFF4F1FF)
    val TextLo = Color(0xFFA9A5C4)
    val Danger = Color(0xFFFF6B6B)
}

@Composable
fun RideTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Pink,
            onPrimary = Color.White,
            secondary = Palette.Teal,
            onSecondary = Palette.Night,
            tertiary = Palette.Sun,
            background = Palette.Night,
            onBackground = Palette.TextHi,
            surface = Palette.Panel,
            onSurface = Palette.TextHi,
            surfaceVariant = Palette.Panel2,
            onSurfaceVariant = Palette.TextLo,
            outline = Palette.Line,
            error = Palette.Danger,
        ),
        content = content,
    )
}

/** The few icons the app needs beyond the core set (Material icon shapes, Apache 2.0). */
object AppIcons {
    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.White))
            .build()

    val Mic = icon(
        "Mic",
        "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11L5,11c0,3.41 2.72,6.23 6,6.72L11,21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z",
    )
    val Camera = icon(
        "Camera",
        "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z",
    )
    val Eye = icon(
        "Eye",
        "M12,4.5C7,4.5 2.73,7.61 1,12c1.73,4.39 6,7.5 11,7.5s9.27,-3.11 11,-7.5c-1.73,-4.39 -6,-7.5 -11,-7.5zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9c-1.66,0 -3,1.34 -3,3s1.34,3 3,3 3,-1.34 3,-3 -1.34,-3 -3,-3z",
    )
    val Stop = icon("Stop", "M6,6h12v12H6z")
}
