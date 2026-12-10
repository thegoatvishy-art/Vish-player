package com.example.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Crisp outlined Material 3 Expressive stroke icons designed specifically to sit inside
 * the pastel organic Settings badges (matching the airy line-art iconography of the reference).
 */
internal object SettingsExpressiveIcons {

    private fun outlinedIcon(
        name: String,
        strokePaths: List<String>,
        fillPaths: List<String> = emptyList(),
        strokeWidth: Float = 1.9f
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        strokePaths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        fillPaths.forEach { d ->
            addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.Black)
            )
        }
    }.build()

    /** Outlined painter's palette with 4 paint dots (Appearance) */
    val PaletteOutline: ImageVector by lazy {
        outlinedIcon(
            name = "PaletteOutline",
            strokePaths = listOf(
                "M12,3C7.03,3 3,7.03 3,12c0,4.97 4.03,9 9,9 1.15,0 2.08,-0.93 2.08,-2.08 0,-0.52 -0.2,-1.02 -0.53,-1.39 -0.32,-0.36 -0.1,-0.93 0.39,-0.93H16c2.76,0 5,-2.24 5,-5 0,-4.42 -4.03,-8.6 -9,-8.6z"
            ),
            fillPaths = listOf(
                "M7.4,11.8a1.15,1.15 0 1,0 0.01,0z",
                "M9.4,7.8a1.15,1.15 0 1,0 0.01,0z",
                "M14.2,7.6a1.15,1.15 0 1,0 0.01,0z",
                "M17.0,11.0a1.15,1.15 0 1,0 0.01,0z"
            )
        )
    }

    /** Outlined smartphone with floating dock pill at bottom (Dock Customization) */
    val PhoneDockOutline: ImageVector by lazy {
        outlinedIcon(
            name = "PhoneDockOutline",
            strokePaths = listOf(
                "M8.2,3h7.6C16.9,3 17.8,3.9 17.8,5v14c0,1.1 -0.9,2 -2,2H8.2c-1.1,0 -2,-0.9 -2,-2V5c0,-1.1 0.9,-2 2,-2z",
                "M9.4,17.2h5.2",
                "M10.4,6.4h3.2"
            )
        )
    }

    /** Outlined screen frame with inner corner layout brackets (Player Layout) */
    val LayoutFrameOutline: ImageVector by lazy {
        outlinedIcon(
            name = "LayoutFrameOutline",
            strokePaths = listOf(
                "M4.5,5.5h15c1.1,0 2,0.9 2,2v9c0,1.1 -0.9,2 -2,2h-15c-1.1,0 -2,-0.9 -2,-2v-9c0,-1.1 0.9,-2 2,-2z",
                "M7.2,11.6V9.2h2.4",
                "M16.8,12.4v2.4h-2.4"
            )
        )
    }

    /** Outlined movie clapperboard with angled top slats (Player) */
    val ClapperboardOutline: ImageVector by lazy {
        outlinedIcon(
            name = "ClapperboardOutline",
            strokePaths = listOf(
                "M4.5,6.2h15c0.9,0 1.7,0.8 1.7,1.7v9.6c0,0.9 -0.8,1.7 -1.7,1.7h-15c-0.9,0 -1.7,-0.8 -1.7,-1.7V7.9c0,-0.9 0.8,-1.7 1.7,-1.7z",
                "M3.0,10.4h18.0",
                "M7.4,6.2l2.1,4.2",
                "M12.2,6.2l2.1,4.2",
                "M17.0,6.2l1.8,3.6"
            )
        )
    }

    /** Outlined studio headphones (Audio) */
    val HeadphonesOutline: ImageVector by lazy {
        outlinedIcon(
            name = "HeadphonesOutline",
            strokePaths = listOf(
                "M4.2,14.5v-2.3C4.2,7.8 7.7,4.3 12,4.3s7.8,3.5 7.8,7.9v2.3",
                "M4.2,14.0h2.2c0.9,0 1.6,0.7 1.6,1.6v2.2c0,0.9 -0.7,1.6 -1.6,1.6H5.6c-0.8,0 -1.4,-0.6 -1.4,-1.4v-4.0z",
                "M19.8,14.0h-2.2c-0.9,0 -1.6,0.7 -1.6,1.6v2.2c0,0.9 0.7,1.6 1.6,1.6h0.8c0.8,0 1.4,-0.6 1.4,-1.4v-4.0z"
            )
        )
    }

    /** Outlined touch-tap finger hand with tap arc (Gestures) */
    val TouchGestureOutline: ImageVector by lazy {
        outlinedIcon(
            name = "TouchGestureOutline",
            strokePaths = listOf(
                "M8.4,8.6C8.1,7.9 8.0,7.2 8.2,6.4 8.6,4.7 10.2,3.6 11.9,3.8 13.7,4.0 15.0,5.6 14.9,7.4 14.9,8.0 14.7,8.5 14.4,9.0",
                "M10.4,13.6V7.5c0,-0.8 0.6,-1.4 1.3,-1.4 0.8,0 1.4,0.6 1.4,1.4v4.2l3.1,1.3c0.9,0.4 1.4,1.3 1.2,2.3l-0.6,3.4c-0.2,0.9 -1.0,1.6 -1.9,1.6H10.1c-0.6,0 -1.2,-0.3 -1.6,-0.7L5.6,16.2c-0.5,-0.5 -0.4,-1.4 0.2,-1.8 0.5,-0.4 1.2,-0.3 1.7,0.1l2.9,1.9"
            )
        )
    }

    /** Outlined rounded folder (Library / File Management) */
    val FolderOutline: ImageVector by lazy {
        outlinedIcon(
            name = "FolderOutline",
            strokePaths = listOf(
                "M3.5,6.6c0,-1.0 0.8,-1.8 1.8,-1.8h4.2l1.8,2.0h7.4c1.0,0 1.8,0.8 1.8,1.8v8.6c0,1.0 -0.8,1.8 -1.8,1.8H5.3c-1.0,0 -1.8,-0.8 -1.8,-1.8V6.6z"
            )
        )
    }

    /** Outlined hardware decoder chip (Codecs) */
    val CodecChipOutline: ImageVector by lazy {
        outlinedIcon(
            name = "CodecChipOutline",
            strokePaths = listOf(
                "M7.2,7.2h9.6c0.8,0 1.4,0.6 1.4,1.4v6.8c0,0.8 -0.6,1.4 -1.4,1.4H7.2c-0.8,0 -1.4,-0.6 -1.4,-1.4V8.6c0,-0.8 0.6,-1.4 1.4,-1.4z",
                "M9.8,9.8h4.4v4.4H9.8z",
                "M9.5,4.2v2.6",
                "M14.5,4.2v2.6",
                "M9.5,17.2v2.6",
                "M14.5,17.2v2.6",
                "M4.2,9.5h1.6",
                "M4.2,14.5h1.6",
                "M18.2,9.5h1.6",
                "M18.2,14.5h1.6"
            )
        )
    }

    /** Outlined subtitle caption box (Subtitles) */
    val SubtitlesOutline: ImageVector by lazy {
        outlinedIcon(
            name = "SubtitlesOutline",
            strokePaths = listOf(
                "M4.5,5.5h15c1.1,0 2,0.9 2,2v9c0,1.1 -0.9,2 -2,2h-15c-1.1,0 -2,-0.9 -2,-2v-9c0,-1.1 0.9,-2 2,-2z",
                "M6.8,12.2h3.0",
                "M12.4,12.2h4.8",
                "M6.8,15.2h6.0",
                "M15.2,15.2h2.0"
            )
        )
    }

    /** Outlined beamed music note (Music Player) */
    val MusicOutline: ImageVector by lazy {
        outlinedIcon(
            name = "MusicOutline",
            strokePaths = listOf(
                "M9.4,16.8V6.6l9.0,-1.8v10.0",
                "M7.0,19.4a2.4,2.0 0 1,0 0.01,0z",
                "M16.0,17.4a2.4,2.0 0 1,0 0.01,0z"
            )
        )
    }

    /** Outlined circular update arrow (Check for Update) */
    val UpdateOutline: ImageVector by lazy {
        outlinedIcon(
            name = "UpdateOutline",
            strokePaths = listOf(
                "M19.4,12.2A7.4,7.4 0 1,1 17.3,6.8",
                "M17.8,3.8v3.6h-3.6"
            )
        )
    }

    /** Outlined person silhouette (Connect) */
    val PersonOutline: ImageVector by lazy {
        outlinedIcon(
            name = "PersonOutline",
            strokePaths = listOf(
                "M12,11.0a3.4,3.4 0 1,0 0,-6.8a3.4,3.4 0 1,0 0,6.8z",
                "M5.4,19.4c0.6,-3.1 3.3,-5.0 6.6,-5.0s6.0,1.9 6.6,5.0"
            )
        )
    }

    /** Outlined info circle (About) */
    val InfoOutline: ImageVector by lazy {
        outlinedIcon(
            name = "InfoOutline",
            strokePaths = listOf(
                "M12,3.5a8.5,8.5 0 1,0 0,17.0a8.5,8.5 0 1,0 0,-17.0z",
                "M12,11.2v4.8"
            ),
            fillPaths = listOf(
                "M12,8.1a1.0,1.0 0 1,0 0.01,0z"
            )
        )
    }

    /** Outlined coffee cup (Buy Me a Coffee) */
    val CoffeeOutline: ImageVector by lazy {
        outlinedIcon(
            name = "CoffeeOutline",
            strokePaths = listOf(
                "M5.2,7.2h10.8v5.8c0,2.8 -2.2,5.0 -5.0,5.0h-0.8c-2.8,0 -5.0,-2.2 -5.0,-5.0V7.2z",
                "M16.0,8.8h1.6c1.4,0 2.4,1.0 2.4,2.3s-1.0,2.3 -2.4,2.3H16.0",
                "M5.2,20.2h11.6"
            )
        )
    }
}
