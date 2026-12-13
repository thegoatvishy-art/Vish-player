package com.example.ui.settings

import com.example.data.model.SettingsCategory

sealed interface SettingsSearchTarget {
    data class Category(val category: SettingsCategory) : SettingsSearchTarget
    data object Updates : SettingsSearchTarget
    data object CreatorProfile : SettingsSearchTarget
    data object BuyMeACoffee : SettingsSearchTarget
}

data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val categoryLabel: String,
    val keywords: List<String>,
    val target: SettingsSearchTarget
)

object SettingsSearchIndex {

    val entries: List<SettingsSearchEntry> = listOf(
        // 1. Appearance
        SettingsSearchEntry(
            id = "theme_mode",
            title = "App Theme & AMOLED Black",
            subtitle = "System Default, Light, Dark, and pure AMOLED Black",
            categoryLabel = "Appearance",
            keywords = listOf("theme", "dark", "light", "system", "amoled", "oled", "black", "appearance"),
            target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
        ),
        SettingsSearchEntry(
            id = "liquid_glass",
            title = "Liquid Glass & Material 3",
            subtitle = "Switch global surface mode and customize blur, frost, and refraction",
            categoryLabel = "Appearance",
            keywords = listOf("glass", "liquid", "material", "frost", "blur", "refraction", "glow"),
            target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
        ),
        SettingsSearchEntry(
            id = "accent_palette",
            title = "Material You & Accent Palette",
            subtitle = "Dynamic wallpaper colors and expressive color presets",
            categoryLabel = "Appearance",
            keywords = listOf("material you", "dynamic color", "wallpaper", "accent", "palette", "color"),
            target = SettingsSearchTarget.Category(SettingsCategory.APPEARANCE)
        ),
        SettingsSearchEntry(
            id = "custom_seekbar",
            title = "Custom Seekbar Styles",
            subtitle = "Rounded Thumb Track, Segmented Track, Smooth Progress Track, and Wavy Seekbar",
            categoryLabel = "Customization",
            keywords = listOf("seekbar", "seek bar", "wavy", "segmented", "smooth", "rounded thumb", "scrubber", "progress"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),
        SettingsSearchEntry(
            id = "player_interaction_effects",
            title = "Player Interaction Effects",
            subtitle = "Ripple, Smooth Ripple, Glow, Jelly, Water, Liquid Wave, Minimal, or None",
            categoryLabel = "Customization",
            keywords = listOf("interaction", "effect", "ripple", "glow", "jelly", "water", "liquid wave", "double tap", "animation"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),
        SettingsSearchEntry(
            id = "corner_radius",
            title = "Independent Corner Radius Controls",
            subtitle = "Settings Cards, Settings Layout, Dock, Music Player, Mini Player, and Video Controls",
            categoryLabel = "Customization",
            keywords = listOf("corner", "radius", "roundness", "settings cards", "settings layout", "dock radius", "mini player radius"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),

        // 2. Customization
        SettingsSearchEntry(
            id = "launcher_icon",
            title = "App Icon Style",
            subtitle = "Choose launcher icon design for VISH PLAYER",
            categoryLabel = "Customization",
            keywords = listOf("icon", "launcher", "logo", "home screen", "app icon"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),
        SettingsSearchEntry(
            id = "video_thumbnails",
            title = "Video Thumbnails & New Labels",
            subtitle = "Thumbnail generator, smart frame capture, and new video badges",
            categoryLabel = "Customization",
            keywords = listOf("thumbnail", "preview", "new label", "badge", "network thumbnails", "select"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),
        SettingsSearchEntry(
            id = "motion_haptics",
            title = "Haptics, Motion & Media Visuals",
            subtitle = "Dynamic artwork backdrop, artwork animation, haptics, and reduced motion",
            categoryLabel = "Customization",
            keywords = listOf("haptic", "vibration", "reduced motion", "artwork", "animation", "visuals"),
            target = SettingsSearchTarget.Category(SettingsCategory.CUSTOMIZATION)
        ),

        // 3. Layouts
        SettingsSearchEntry(
            id = "dock_layout",
            title = "Dock Layout, Liquid Lens & Height",
            subtitle = "Switch Classic or Liquid Lens dock UI, lens zoom, length, height from bottom, and icon scale",
            categoryLabel = "Layouts",
            keywords = listOf("dock", "layout", "liquid lens", "lens zoom", "classic", "height", "bottom", "scale", "indicator", "length", "pill"),
            target = SettingsSearchTarget.Category(SettingsCategory.LAYOUTS)
        ),
        SettingsSearchEntry(
            id = "settings_search_dock_layout",
            title = "Settings Search Dock",
            subtitle = "Floating search bar height from bottom, bar & icon transparency, and length",
            categoryLabel = "Layouts",
            keywords = listOf("search dock", "search bar", "floating", "transparency", "opacity", "height", "bottom", "length", "glass"),
            target = SettingsSearchTarget.Category(SettingsCategory.LAYOUTS)
        ),
        SettingsSearchEntry(
            id = "mini_player_layout",
            title = "Mini Player Layout & Control Order",
            subtitle = "Mini player length, width, control visibility & ordering, background style",
            categoryLabel = "Layouts",
            keywords = listOf("mini player", "popup", "order", "length", "width", "background", "controls"),
            target = SettingsSearchTarget.Category(SettingsCategory.LAYOUTS)
        ),
        SettingsSearchEntry(
            id = "music_pill_layout",
            title = "Music Player Pill & Favorite Position",
            subtitle = "Music control pill length and relocate favorite icon to top bar",
            categoryLabel = "Layouts",
            keywords = listOf("music pill", "favorite", "heart", "favourite", "control pill", "top bar"),
            target = SettingsSearchTarget.Category(SettingsCategory.LAYOUTS)
        ),

        // 4. Video Player
        SettingsSearchEntry(
            id = "video_player_preview",
            title = "Interactive Video Player Controls",
            subtitle = "Tap top-right or bottom-left preview regions to customize controls",
            categoryLabel = "Video Player",
            keywords = listOf("video player", "controls", "layout", "shortcuts", "top right", "bottom left", "preview"),
            target = SettingsSearchTarget.Category(SettingsCategory.VIDEO_PLAYER)
        ),
        SettingsSearchEntry(
            id = "video_seek_bar_style",
            title = "Seek Bar Style & Controls Opacity",
            subtitle = "Choose Wavy, Thick, or Liquid iOS seek bar and controls transparency",
            categoryLabel = "Video Player",
            keywords = listOf("seek bar", "wavy", "thick", "liquid ios", "scrubber", "opacity", "transparency"),
            target = SettingsSearchTarget.Category(SettingsCategory.VIDEO_PLAYER)
        ),
        SettingsSearchEntry(
            id = "preferred_audio_track",
            title = "Preferred Audio Track & Long Press Speed",
            subtitle = "Auto-select Hindi or preferred audio language and hold-to-speed multiplier",
            categoryLabel = "Video Player",
            keywords = listOf("preferred track", "audio language", "hindi", "long press", "speed", "2x", "pip", "resume"),
            target = SettingsSearchTarget.Category(SettingsCategory.VIDEO_PLAYER)
        ),

        // 5. Music Player
        SettingsSearchEntry(
            id = "music_mini_settings",
            title = "Mini Player Display & Progress Intensity",
            subtitle = "Show floating mini player, artwork, title, artist, and progress color intensity",
            categoryLabel = "Music Player",
            keywords = listOf("mini player", "artwork", "progress", "intensity", "title", "artist", "floating"),
            target = SettingsSearchTarget.Category(SettingsCategory.MUSIC_PLAYER)
        ),
        SettingsSearchEntry(
            id = "music_lyrics_settings",
            title = "Lyrics Providers & Animations",
            subtitle = "Synced sources, scroll smoothness, inactive dim, bounce, and word-sync",
            categoryLabel = "Music Player",
            keywords = listOf("lyrics", "lrc", "word synced", "bounce", "scroll", "dim", "provider", "lrclib", "betterlyrics"),
            target = SettingsSearchTarget.Category(SettingsCategory.MUSIC_PLAYER)
        ),
        SettingsSearchEntry(
            id = "music_gestures_settings",
            title = "Music Player Gestures",
            subtitle = "Double-tap center play/pause and left/right seek interval (5s–30s)",
            categoryLabel = "Music Player",
            keywords = listOf("music gestures", "double tap", "seek", "interval", "center", "play pause"),
            target = SettingsSearchTarget.Category(SettingsCategory.MUSIC_PLAYER)
        ),

        // 6. Subtitles
        SettingsSearchEntry(
            id = "subtitles_language_ass",
            title = "Preferred Subtitle Language & ASS Override",
            subtitle = "Default English track selection and force override ASS/SSA styling",
            categoryLabel = "Subtitles",
            keywords = listOf("subtitles", "language", "english", "ass", "ssa", "override", "captions"),
            target = SettingsSearchTarget.Category(SettingsCategory.SUBTITLES)
        ),
        SettingsSearchEntry(
            id = "subtitles_fonts_sources",
            title = "Subtitle Fonts, Sources & Colors",
            subtitle = "Fonts folder, custom .ttf/.otf font picker, subtitle sources, sizes, and colors",
            categoryLabel = "Subtitles",
            keywords = listOf("font", "ttf", "otf", "subtitle sources", "size", "color", "primary", "secondary"),
            target = SettingsSearchTarget.Category(SettingsCategory.SUBTITLES)
        ),

        // 7. Folders
        SettingsSearchEntry(
            id = "folders_blacklist_filter",
            title = "Blacklist Folders & Scan Filters",
            subtitle = "Hide folders from library, hidden folder scan, and filter small files",
            categoryLabel = "Folders",
            keywords = listOf("folders", "blacklist", "hidden", "small files", "filter", "scan", "library"),
            target = SettingsSearchTarget.Category(SettingsCategory.FOLDERS)
        ),
        SettingsSearchEntry(
            id = "folders_rescan_cache",
            title = "Force Rescan & Clear Cache",
            subtitle = "Re-index device videos and audio or clear regeneratable thumbnail caches",
            categoryLabel = "Folders",
            keywords = listOf("rescan", "refresh", "clear cache", "cache", "storage", "thumbnails"),
            target = SettingsSearchTarget.Category(SettingsCategory.FOLDERS)
        ),

        // 8. Codecs
        SettingsSearchEntry(
            id = "codecs_capabilities",
            title = "Codecs & Decoder Capabilities",
            subtitle = "Real device HW/SW video, audio, subtitle, and container support diagnostics",
            categoryLabel = "Codecs",
            keywords = listOf("codec", "decoder", "hw", "hw+", "sw", "hevc", "av1", "vp9", "ac3", "dts", "mkv", "buffer"),
            target = SettingsSearchTarget.Category(SettingsCategory.CODECS)
        ),

        // 9. Backup & Restore
        SettingsSearchEntry(
            id = "backup_restore",
            title = "Backup & Restore Settings",
            subtitle = "Export validated JSON settings backup or restore from file",
            categoryLabel = "Backup & Restore",
            keywords = listOf("backup", "restore", "export", "import", "json", "save settings"),
            target = SettingsSearchTarget.Category(SettingsCategory.BACKUP_RESTORE)
        ),

        // 10. Updates
        SettingsSearchEntry(
            id = "updates",
            title = "App Updates",
            subtitle = "Check GitHub releases and automatic update notifications",
            categoryLabel = "Updates",
            keywords = listOf("update", "version", "release", "github", "apk", "download"),
            target = SettingsSearchTarget.Updates
        ),

        // 11. Connect
        SettingsSearchEntry(
            id = "connect",
            title = "Connect with Creator",
            subtitle = "Instagram, GitHub repository, and project updates",
            categoryLabel = "Connect",
            keywords = listOf("connect", "creator", "developer", "instagram", "github", "social", "profile"),
            target = SettingsSearchTarget.CreatorProfile
        ),

        // 12. Buy Me a Coffee
        SettingsSearchEntry(
            id = "buy_me_a_coffee",
            title = "Buy Me a Coffee",
            subtitle = "Support VISH PLAYER development",
            categoryLabel = "Buy Me a Coffee",
            keywords = listOf("coffee", "buy me a coffee", "donate", "support", "tip"),
            target = SettingsSearchTarget.BuyMeACoffee
        ),

        // 13. About
        SettingsSearchEntry(
            id = "about_diagnostics",
            title = "About, Diagnostic Logging, Feedback & Report",
            subtitle = "App info, optional diagnostic logs (.txt / .zip), log folder, feedback & bug report",
            categoryLabel = "About",
            keywords = listOf("about", "diagnostics", "diagnostic logging", "logs", "log folder", "txt", "zip", "feedback", "report", "bug", "version", "credits"),
            target = SettingsSearchTarget.Category(SettingsCategory.ABOUT)
        )
    )

    fun search(query: String): List<SettingsSearchEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val tokens = trimmed.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()
        return entries.mapNotNull { entry ->
            val titleLower = entry.title.lowercase()
            val subtitleLower = entry.subtitle.lowercase()
            val categoryLower = entry.categoryLabel.lowercase()
            val keywordsLower = entry.keywords.map { it.lowercase() }
            val matchesAll = tokens.all { token ->
                titleLower.contains(token) ||
                    subtitleLower.contains(token) ||
                    categoryLower.contains(token) ||
                    keywordsLower.any { it.contains(token) }
            }
            if (!matchesAll) return@mapNotNull null
            val score = when {
                titleLower.startsWith(trimmed.lowercase()) -> 100
                titleLower.contains(trimmed.lowercase()) -> 80
                keywordsLower.any { it == trimmed.lowercase() } -> 70
                categoryLower.contains(trimmed.lowercase()) -> 50
                else -> 30
            }
            entry to score
        }
            .sortedByDescending { it.second }
            .map { it.first }
    }
}

fun buildSettingsSearchCatalog(): List<SettingsSearchEntry> = SettingsSearchIndex.entries

fun filterSettingsSearchEntries(
    query: String,
    catalog: List<SettingsSearchEntry> = SettingsSearchIndex.entries
): List<SettingsSearchEntry> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return catalog
    return SettingsSearchIndex.search(trimmed)
}

