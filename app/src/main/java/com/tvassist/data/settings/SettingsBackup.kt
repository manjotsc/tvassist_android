package com.tvassist.data.settings

import kotlinx.serialization.Serializable

/** Serializable snapshot of all settings, used for backup/restore. */
@Serializable
data class SettingsBackup(
    val version: Int = 1,
    val baseUrl: String = "",
    val token: String = "",
    /** Verify the HA TLS certificate. Off allows a self-signed cert on a private (LAN) host. */
    val verifySsl: Boolean = true,
    val importedEntityIds: List<String> = emptyList(),
    val sidebarEntityIds: List<String> = emptyList(),
    val overlayLayout: OverlayLayout = OverlayLayout(),
    val entityOverrides: Map<String, EntityOverride> = emptyMap(),
    val triggerKeyCode: Int = 0,
    val micKeyCode: Int = 0,
    val volumeHoldFix: Boolean = false,
    val volumeHoldFixSeconds: Int = DEFAULT_VOLUME_HOLD_FIX_SECONDS,
    val launcherChannel: Boolean = false,
    val assistMicId: String = "",
    val assistPipelineId: String = "",
    val autoCloseSeconds: Int = DEFAULT_AUTO_CLOSE_SECONDS,
    val overlayPosition: String = "RIGHT",
    val overlayCornerRadius: Int = 22,
    val overlayMargin: Int = 32,
    val overlayOpacity: Int = 95,
    val overlayBgColor: Int = DEFAULT_OVERLAY_BG,
    val overlayTileColor: Int = DEFAULT_OVERLAY_TILE,
    val overlayAccentColor: Int = DEFAULT_OVERLAY_ACCENT,
    val overlayBorderColor: Int = DEFAULT_OVERLAY_ACCENT,
    val overlayBorderEnabled: Boolean = true,
    val overlayIconOnColor: Int = DEFAULT_OVERLAY_ICON_ON,
    val overlayIconOffColor: Int = DEFAULT_OVERLAY_ICON_OFF,
    val overlayFocusColor: Int = DEFAULT_OVERLAY_ACCENT,
    val overlaySizeScale: Int = DEFAULT_OVERLAY_SIZE,
    val overlayAnimStyle: String = DEFAULT_OVERLAY_ANIM,
    val overlayAnimSpeedMs: Int = DEFAULT_OVERLAY_ANIM_MS,
    val dimLevel: Int = 0,
    val clockEnabled: Boolean = false,
    val clockCorner: String = "TOP_END",
    val clockColor: Int = 0,
    val clockSeconds: Boolean = false,
    val clock24Hour: Boolean = false,
    val clockSize: Int = 44,
    val localCameras: List<LocalCamera> = emptyList(),
    val mapCards: List<MapCard> = emptyList(),
    // Service + notification config (added later; old backups fall back to these defaults).
    val keepAlive: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val notificationPort: Int = 8455,
    val notificationDefaultDuration: Int = 8,
    val interactiveEnlargeTimeout: Int = 0,
    val notificationToken: String = "",
    val streamPlayer: String = "auto",
    val googleMapsApiKey: String = "",
    val mapStyle: String = "roadmap",
    val mapTraffic: Boolean = false,
    val mapProvider: String = "",
    val mapOsmDark: Boolean = true,
    // Audio & announcements (TTS + sound files); per-TV defaults, overridable per HA call.
    val announceEnabled: Boolean = true,
    val announceVolume: Int = 100,
    val announceDuckMode: String = "duck",
    val announceLanguage: String = "",
    val announceSpeakMode: String = "both",
    val announceSoundRepeat: String = "once",
    val announceSpeakRepeat: String = "once",
    val announceRepeatGap: Int = 2,
    val collectLogs: Boolean = true,
    val persistLogs: Boolean = false,
    // Settings.detailedLogsUntil is deliberately not backed up — see there.
)

/** Where settings backups are written/read. APP = private folder; others survive uninstall. */
enum class BackupLocation {
    APP, DOWNLOAD, USB;

    val label: String get() = when (this) { APP -> "App"; DOWNLOAD -> "Download"; USB -> "USB" }
    /**
     * Whether this location needs a storage grant from the user. Download and USB both go through
     * MediaStore on Android 10+ (Q), which needs no permission for the app's own files, so only the
     * pre-Q (legacy external storage) path still requires a grant.
     */
    val needsAllFiles: Boolean get() = when (this) {
        APP -> false
        DOWNLOAD, USB -> android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q
    }
}

/** One backup file on disk, surfaced to the restore picker. [path] is a stable id. */
data class BackupInfo(
    val path: String,
    val name: String,
    val timestampMs: Long,
    val sizeBytes: Long,
    val location: BackupLocation,
)
