package com.vmn.launchenr.model

import java.util.UUID

enum class ThemeMode(val label: String) {
    DARK("Tối"),
    LIGHT("Sáng"),
    AUTO("Tự động")
}

enum class RefreshMode(val label: String, val targetHz: Float) {
    AUTO("Tự động", 0f),
    ECO_60("Tiết kiệm 60Hz", 60f),
    MAX_120("Mượt tối đa 120Hz+", 120f)
}

data class WallpaperPreset(
    val id: String,
    val name: String,
    val startColor: Long,
    val midColor: Long,
    val endColor: Long
)

val DEFAULT_WALLPAPER_PRESETS = listOf(
    WallpaperPreset("obsidian", "Obsidian Glass", 0xFF0E1118, 0xFF171D2B, 0xFF090B10),
    WallpaperPreset("aurora", "Aurora Dusk", 0xFF0F2027, 0xFF203A43, 0xFF2C5364),
    WallpaperPreset("sunset", "Amber Velvet", 0xFF1F1124, 0xFF3E1E3A, 0xFF1A1423),
    WallpaperPreset("ocean", "Deep Sapphire", 0xFF081229, 0xFF0E2A47, 0xFF07111F),
    WallpaperPreset("emerald", "Nordic Pine", 0xFF0B1F1C, 0xFF153B34, 0xFF0A1412),
    WallpaperPreset("daylight", "Pearl Sky", 0xFFDDE7F5, 0xFFEDF2FA, 0xFFCFE0F5)
)

data class AppItem(
    val id: String,
    val label: String,
    val packageName: String? = null,
    val badge: String? = null,
    val accentColor: Long = 0xFF3B82F6,
    val isCustom: Boolean = false
)

data class FolderItem(
    val id: String = "folder_${UUID.randomUUID().toString().take(8)}",
    val name: String = "Thư mục",
    val appIds: List<String> = emptyList()
)

data class PlacedItem(
    val itemId: String,
    val isFolder: Boolean = false,
    val pageIndex: Int = 0,
    /** Normalized free-form position (0f..1f) relative to page canvas */
    val normX: Float = 0f,
    val normY: Float = 0f
)

data class LauncherPrefs(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val refreshMode: RefreshMode = RefreshMode.AUTO,
    val showFps: Boolean = false,
    val fullScreenMode: Boolean = false,
    val useSystemWallpaper: Boolean = true,
    val wallpaperPresetId: String = "obsidian",
    val customWallpaperUri: String? = null,
    val wallpaperBlurDp: Float = 8f
)

data class LauncherState(
    val apps: Map<String, AppItem> = emptyMap(),
    val folders: Map<String, FolderItem> = emptyMap(),
    val placements: List<PlacedItem> = emptyList(),
    val dockAppIds: List<String> = emptyList(),
    val removedAppIds: List<String> = emptyList(),
    val pageCount: Int = 2,
    val prefs: LauncherPrefs = LauncherPrefs()
)
