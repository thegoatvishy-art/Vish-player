package com.example.ui.settings

import com.example.data.model.SettingsCategory

sealed class SettingsSearchTarget {
    data class Category(val category: SettingsCategory) : SettingsSearchTarget()
    data object Updates : SettingsSearchTarget()
    data object CreatorProfile : SettingsSearchTarget()
    data object BuyMeACoffee : SettingsSearchTarget()
}

data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val sectionLabel: String,
    val keywords: List<String>,
    val target: SettingsSearchTarget
)

fun buildSettingsSearchCatalog(): List<SettingsSearchEntry> = listOf(
    SettingsSearchEntry(
        id = "appearance",
        title = SettingsCategory.APPEARANCE.title,
        subtitle = "Liquid Glass, themes, AMOLED Black, app icons, thumbnails & haptics",
        sectionLabel = "UI & Appearance",
        keywords = listOf(
            "global appearance", "material 3", "glass", "liquid glass", "frost", "backdrop opacity",
            "refraction", "edge width", "refraction strength", "depth effect", "chromatic aberration",
            "glass glow", "theme", "light", "dark", "amoled", "black", "system", "dynamic color",
            "material you", "accent", "palette", "app icon", "custom icon", "launcher",
            "material premium", "glass premium", "liquid crystal", "frosted obsidian",
            "aurora prism", "reduced motion", "reduce motion", "artwork", "wavy",
            "new video", "unplayed", "badge", "label", "days",
            "thumbnail", "thumbnails", "generator", "android thumbnails", "native fallback",
            "strategy", "smart", "tap thumbnail", "select", "network thumbnails",
            "haptics", "vibration", "tactile"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
    ),
    SettingsSearchEntry(
        id = "liquid_glass",
        title = "Liquid Glass Customization",
        subtitle = "Frost, backdrop opacity, refraction, depth, chromatic aberration & glow",
        sectionLabel = "Appearance",
        keywords = listOf(
            "liquid glass", "glass", "frost", "blur", "opacity", "refraction",
            "edge width", "strength", "depth", "chromatic", "aberration", "glow", "material 3"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
    ),
    SettingsSearchEntry(
        id = "thumbnails_settings",
        title = "Thumbnails & New Video Labels",
        subtitle = "Thumbnail generator, Smart 36% strategy, tap-to-select & unplayed NEW labels",
        sectionLabel = "Appearance",
        keywords = listOf(
            "thumbnail", "thumbnails", "generator", "strategy", "smart", "midpoint",
            "tap thumbnail", "network thumbnails", "mobile data", "new video", "unplayed", "badge"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
    ),
    SettingsSearchEntry(
        id = "haptics_settings",
        title = "Haptics",
        subtitle = "Global tactile vibration feedback across controls",
        sectionLabel = "Appearance",
        keywords = listOf("haptics", "haptic", "vibration", "tactile", "feedback"),
        target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
    ),
    SettingsSearchEntry(
        id = "dock_customization",
        title = SettingsCategory.DOCK.title,
        subtitle = "Main dock, control pill, mini player, Liquid Glass & opacity",
        sectionLabel = "UI & Appearance",
        keywords = listOf(
            "dock", "pill", "glass", "liquid glass", "blur", "opacity", "transparency",
            "corner radius", "length", "mini player", "music control", "material 3", "reset dock"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.DOCK)
    ),
    SettingsSearchEntry(
        id = "player_layout",
        title = SettingsCategory.PLAYER_LAYOUT.title,
        subtitle = "Video controls styling, orientation, aspect ratio & shortcuts",
        sectionLabel = "UI & Appearance",
        keywords = listOf(
            "player layout", "controls", "glass controls", "orientation", "landscape", "portrait",
            "aspect ratio", "shortcuts", "bottom bar", "lock", "zoom", "pip"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.PLAYER_LAYOUT)
    ),
    SettingsSearchEntry(
        id = "player",
        title = SettingsCategory.PLAYER.title,
        subtitle = "Resume playback, custom zoom, PiP & video background play",
        sectionLabel = "Playback & Controls",
        keywords = listOf(
            "player", "video", "resume", "remember position", "custom zoom", "picture in picture",
            "pip", "background play", "orientation", "aspect"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.PLAYER)
    ),
    SettingsSearchEntry(
        id = "audio",
        title = SettingsCategory.AUDIO.title,
        subtitle = "Audio focus, hardware/software audio decoder & background music",
        sectionLabel = "Playback & Controls",
        keywords = listOf(
            "audio", "sound", "focus", "headphones", "background music", "decoder", "sync", "track"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.AUDIO)
    ),
    SettingsSearchEntry(
        id = "gestures",
        title = SettingsCategory.GESTURES.title,
        subtitle = "Double-tap seek, hold & swipe speed, brightness, volume & zoom",
        sectionLabel = "Playback & Controls",
        keywords = listOf(
            "gestures", "double tap", "seek", "long press", "speed", "hold", "swipe",
            "brightness", "volume", "pinch", "zoom", "2x", "4x"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.GESTURES)
    ),
    SettingsSearchEntry(
        id = "subtitles",
        title = SettingsCategory.SUBTITLES.title,
        subtitle = "Dual subtitles, font size, colors, outline & vertical position",
        sectionLabel = "Playback & Controls",
        keywords = listOf(
            "subtitles", "captions", "srt", "vtt", "dual", "primary", "secondary", "font", "delay"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.SUBTITLES)
    ),
    SettingsSearchEntry(
        id = "library",
        title = SettingsCategory.LIBRARY.title,
        subtitle = "Auto-scan library, sorting, SAF folders & playback history",
        sectionLabel = "File Management",
        keywords = listOf(
            "library", "storage", "folders", "saf", "scan", "sort", "history", "clear history", "files"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.LIBRARY)
    ),
    SettingsSearchEntry(
        id = "codecs",
        title = SettingsCategory.CODECS.title,
        subtitle = "HW, HW+ and SW decoders, network buffering & stream profiles",
        sectionLabel = "Media Settings",
        keywords = listOf(
            "codecs", "hardware", "software", "hw", "hw+", "sw", "decoder", "buffer", "network", "stream"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.CODECS)
    ),
    SettingsSearchEntry(
        id = "music_player",
        title = SettingsCategory.MUSIC_PLAYER.title,
        subtitle = "Mini player popup, lyrics display, translation & playback speed",
        sectionLabel = "Media Settings",
        keywords = listOf(
            "music", "popup", "mini player", "lyrics", "translation", "lrc", "ttml", "songs", "audio"
        ),
        target = SettingsSearchTarget.Category(SettingsCategory.MUSIC_PLAYER)
    ),
    SettingsSearchEntry(
        id = "check_for_update",
        title = "Check for Update",
        subtitle = "GitHub Releases updates & device codec diagnostics",
        sectionLabel = "About & Support",
        keywords = listOf("update", "version", "github", "release", "changelog", "diagnostics", "apk"),
        target = SettingsSearchTarget.Updates
    ),
    SettingsSearchEntry(
        id = "connect",
        title = "Connect",
        subtitle = "VISHY • Creator Profile, Instagram & GitHub",
        sectionLabel = "About & Support",
        keywords = listOf("connect", "creator", "profile", "vishy", "vishay", "vikas", "instagram", "github", "contact"),
        target = SettingsSearchTarget.CreatorProfile
    ),
    SettingsSearchEntry(
        id = "buy_me_a_coffee",
        title = "Buy Me a Coffee",
        subtitle = "Support ongoing VISH PLAYER development",
        sectionLabel = "About & Support",
        keywords = listOf("coffee", "donate", "support", "sponsor", "tip"),
        target = SettingsSearchTarget.BuyMeACoffee
    )
)

fun filterSettingsSearchEntries(
    query: String,
    catalog: List<SettingsSearchEntry> = buildSettingsSearchCatalog()
): List<SettingsSearchEntry> {
    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return catalog

    return catalog
        .mapNotNull { entry ->
            val titleLower = entry.title.lowercase()
            val subtitleLower = entry.subtitle.lowercase()
            val sectionLower = entry.sectionLabel.lowercase()
            val keywordsLower = entry.keywords.map { it.lowercase() }

            val matchesAll = tokens.all { token ->
                titleLower.contains(token) ||
                    subtitleLower.contains(token) ||
                    sectionLower.contains(token) ||
                    keywordsLower.any { it.contains(token) }
            }
            if (!matchesAll) return@mapNotNull null

            val score = tokens.sumOf { token ->
                when {
                    titleLower.startsWith(token) -> 4
                    titleLower.contains(token) -> 3
                    keywordsLower.any { it.startsWith(token) } -> 2
                    else -> 1
                }
            }
            entry to score
        }
        .sortedByDescending { it.second }
        .map { it.first }
}
