package com.tvassist.data.settings

// Default overlay colors (ARGB) for fresh installs — match the original hardcoded palette.
const val DEFAULT_OVERLAY_BG = 0xFF12161B.toInt()
const val DEFAULT_OVERLAY_TILE = 0xFF2A2F37.toInt()
const val DEFAULT_OVERLAY_ACCENT = 0xFFF39C12.toInt()
const val DEFAULT_OVERLAY_ICON_ON = 0xFFEAEDF0.toInt()
const val DEFAULT_OVERLAY_ICON_OFF = 0xFF9AA3AE.toInt()

// Overlay bar size (percent of the base layout) and open/close motion defaults.
const val DEFAULT_OVERLAY_SIZE = 100
const val OVERLAY_ANIM_SLIDE = "slide"
const val OVERLAY_ANIM_FADE = "fade"
const val OVERLAY_ANIM_NONE = "none"
const val DEFAULT_OVERLAY_ANIM = OVERLAY_ANIM_SLIDE
const val DEFAULT_OVERLAY_ANIM_MS = 220

/** Persisted connection + key-mapping configuration. */
data class Settings(
    val baseUrl: String = "",
    val token: String = "",
    /**
     * Verify the Home Assistant TLS certificate. Turning this off lets a self-signed / private-CA
     * cert connect, but only when the host resolves entirely into private address space — see
     * [com.tvassist.data.ha.InsecureTls]. Ignored for `http://` and for public hosts.
     */
    val verifySsl: Boolean = true,
    /** Curated entities the app tracks/loads (the imported pool). */
    val importedEntityIds: List<String> = emptyList(),
    /** Legacy flat list of overlay entities; migrated into [overlayLayout]. */
    val sidebarEntityIds: List<String> = emptyList(),
    /** Structured overlay layout (rows/columns/tiles). */
    val overlayLayout: OverlayLayout = OverlayLayout(),
    /** Per-entity customizations (name/icon/press actions), keyed by entity id. */
    val entityOverrides: Map<String, EntityOverride> = emptyMap(),
    /** KeyEvent keycode that opens the overlay (0 = unset). */
    val triggerKeyCode: Int = 0,
    /** KeyEvent keycode that opens Assist and starts listening (0 = unset). */
    val micKeyCode: Int = 0,
    /**
     * Pause key capture for a few seconds after the volume changes, so a held volume button
     * repeats (issue #6). Off by default: it leaves the trigger and mic keys dead for that window.
     * See [com.tvassist.keymap.KeyCaptureService].
     */
    val volumeHoldFix: Boolean = false,
    /** How long that pause lasts after the last volume change. */
    val volumeHoldFixSeconds: Int = DEFAULT_VOLUME_HOLD_FIX_SECONDS,
    /**
     * Publish a "TV Assist" channel on the launcher whose card opens the sidebar (issue #9). Off by
     * default: on the stock home screen it adds a row the user did not ask for. See
     * [com.tvassist.data.launcher.LauncherChannel].
     */
    val launcherChannel: Boolean = false,
    /**
     * Which microphone Assist listens with: blank = auto, "recognizer" = the TV's own recogniser
     * (the only route to a remote's mic), or a "dev:<type>:<name>" audio input. See
     * [com.tvassist.data.assist.listMicChoices].
     */
    val assistMicId: String = "",
    /**
     * Which Assist pipeline transcribes speech. Blank means HA's preferred one — which is also the
     * one that fails when speech-to-text is only configured on some *other* pipeline, so this
     * exists to reach that one. See [com.tvassist.data.ha.AssistPipeline].
     */
    val assistPipelineId: String = "",
    /** Seconds of inactivity before the overlay auto-closes (0 = never). */
    val autoCloseSeconds: Int = DEFAULT_AUTO_CLOSE_SECONDS,
    /** Where the floating overlay docks (enum name). */
    val overlayPosition: String = OverlayPosition.RIGHT.name,
    /** Corner radius of the floating bar, in dp (0 = square). */
    val overlayCornerRadius: Int = 22,
    /** Margin the bar floats from the screen edges, in dp. */
    val overlayMargin: Int = 32,
    /** Background opacity of the bar, 0-100. */
    val overlayOpacity: Int = 95,
    /** Overlay panel background color (ARGB). */
    val overlayBgColor: Int = DEFAULT_OVERLAY_BG,
    /** Overlay tile color (ARGB). */
    val overlayTileColor: Int = DEFAULT_OVERLAY_TILE,
    /** Overlay accent/highlight color (ARGB). */
    val overlayAccentColor: Int = DEFAULT_OVERLAY_ACCENT,
    /** Overlay panel hairline border color (ARGB) and whether it's drawn. */
    val overlayBorderColor: Int = DEFAULT_OVERLAY_ACCENT,
    val overlayBorderEnabled: Boolean = true,
    /** Entity icon tint when on/active and when off/inactive (ARGB). */
    val overlayIconOnColor: Int = DEFAULT_OVERLAY_ICON_ON,
    val overlayIconOffColor: Int = DEFAULT_OVERLAY_ICON_OFF,
    /** Highlight color of the focused tile as you navigate the overlay (ARGB). */
    val overlayFocusColor: Int = DEFAULT_OVERLAY_ACCENT,
    /** Overlay bar size as a percent of the base layout (100 = default). */
    val overlaySizeScale: Int = DEFAULT_OVERLAY_SIZE,
    /** Open/close motion style: "slide" / "fade" / "none". */
    val overlayAnimStyle: String = DEFAULT_OVERLAY_ANIM,
    /** Open/close motion duration in milliseconds. */
    val overlayAnimSpeedMs: Int = DEFAULT_OVERLAY_ANIM_MS,
    /** Keep a foreground service alive so the overlay/connection stay warm in the background. */
    val keepAlive: Boolean = true,
    /** Run the REST notification server so Home Assistant can push toasts to the TV. */
    val notificationsEnabled: Boolean = false,
    /** Port the notification REST server listens on. */
    val notificationPort: Int = 8455,
    /** Default seconds a notification stays when the push doesn't specify a duration (0 = persistent). */
    val notificationDefaultDuration: Int = 8,
    /** Seconds an opened (enlarged) interactive notification is kept before auto-closing; 0 = stay
     *  until BACK. A push can override per notification with `enlarge_timeout`. */
    val interactiveEnlargeTimeout: Int = 0,
    /** Optional shared secret for the notify server; blank = no auth (accept any LAN request). */
    val notificationToken: String = "",
    /** Default video engine for streams: auto / exoplayer / vlc. */
    val streamPlayer: String = "auto",
    /** Google Maps Platform API key for the person map (blank = free OpenStreetMap tiles). */
    val googleMapsApiKey: String = "",
    /** Google map style when a key is set: roadmap / satellite. */
    val mapStyle: String = "roadmap",
    /** Overlay live traffic on the person map (Google only). */
    val mapTraffic: Boolean = false,
    /** Which map (`MapSource` key); blank = the old rule, Google if a key is set else OpenStreetMap. */
    val mapProvider: String = "",
    /** OpenStreetMap drawn dark (else light). Absent in old backups → dark. */
    val mapOsmDark: Boolean = true,
    /** Master switch for TTS/sound announcements on this TV. */
    val announceEnabled: Boolean = true,
    /** Default announcement volume 0-100 (relative), when a push doesn't specify one. */
    val announceVolume: Int = 100,
    /** How the current TV audio reacts while announcing: "off" / "duck" / "pause". */
    val announceDuckMode: String = "duck",
    /** Default TTS language (BCP-47, e.g. "en-US"); blank = device default. */
    val announceLanguage: String = "",
    /**
     * How a notification's title and message are voiced when `speak` is on: "both" = one utterance
     * "Title. Message"; "separate" = title then message as two utterances; "message"/"title" = only
     * that field. A push can override this per announcement with `speak_mode`.
     */
    val announceSpeakMode: String = "both",
    /**
     * Whether a notification's sound file plays once or loops until the notification leaves the
     * screen: "once" / "loop". A push can override with `sound_repeat`.
     */
    val announceSoundRepeat: String = "once",
    /**
     * Whether a spoken notification is read once or repeats until the notification leaves the
     * screen: "once" / "loop". A push can override with `speak_repeat`.
     */
    val announceSpeakRepeat: String = "once",
    /** Seconds of pause between repeats of a repeating spoken announcement. A push can override with
     * `speak_repeat_gap`. */
    val announceRepeatGap: Int = 2,
    /** Collect this app's log for issue reports (Settings → Logs). See LogCollector. */
    val collectLogs: Boolean = true,
    /** Also keep the log in rotating files so it survives a restart; off = memory only. */
    val persistLogs: Boolean = false,
    /**
     * Epoch ms "Detailed logging" turns itself off at; 0 = off. See DiagLog. Not in backups: it is
     * a 24-hour window, and restoring one would either do nothing (expired) or switch extra
     * logging back on that nobody asked for on this TV.
     */
    val detailedLogsUntil: Long = 0L,
    /** App-defined cameras (direct stream URLs, bypassing HA's HLS). */
    val localCameras: List<LocalCamera> = emptyList(),
    /** App-defined multi-entity location maps; each surfaces as a synthetic "map.ta_<id>" entity. */
    val mapCards: List<MapCard> = emptyList(),
    /** Ambiance dimming layer opacity over the TV picture, 0-95 (0 = off). */
    val dimLevel: Int = 0,
    /** Always-on corner clock overlay. */
    val clockEnabled: Boolean = false,
    /** Which screen corner the clock sits in (DisplayCorner enum name). */
    val clockCorner: String = DisplayCorner.TOP_END.name,
    /** Clock text color (ARGB); 0 = auto (white). */
    val clockColor: Int = 0,
    /** Show seconds on the clock. */
    val clockSeconds: Boolean = false,
    /** Use 24-hour time instead of 12-hour with AM/PM. */
    val clock24Hour: Boolean = false,
    /** Clock text size in sp. */
    val clockSize: Int = 44,
) {
    /**
     * Whether anything still needs [com.tvassist.overlay.KeepAliveService] running.
     *
     * One predicate rather than four copies of the same boolean chain, because the copies had
     * already drifted apart and the two toggles were the ones that were wrong: turning keep-alive
     * off stopped the service even when notifications, a dim/clock display or a bound mic key still
     * depended on it, taking the notification server and the voice bar down with it.
     *
     * The mic key belongs here for the same reason it belongs in the boot condition — the voice bar
     * is drawn by that service's overlay window and by nothing else, so stopping it does not degrade
     * voice, it makes the button do nothing at all, silently.
     */
    val needsKeepAlive: Boolean
        get() = keepAlive || notificationsEnabled || dimLevel > 0 || clockEnabled || micKeyCode != 0
}

/** A screen corner for the clock / fixed overlays. */
enum class DisplayCorner {
    TOP_START, TOP_END, BOTTOM_START, BOTTOM_END;

    companion object {
        fun fromName(name: String?): DisplayCorner = entries.firstOrNull { it.name == name } ?: TOP_END

        /** Accepts both our enum names and TvOverlay's hot-corner strings. */
        fun fromAny(raw: String?): DisplayCorner = when (raw?.trim()?.lowercase()) {
            "top_start", "top-start", "top_left", "top-left", "topleft" -> TOP_START
            "top_end", "top-end", "top_right", "top-right", "topright" -> TOP_END
            "bottom_start", "bottom-start", "bottom_left", "bottom-left", "bottomleft" -> BOTTOM_START
            "bottom_end", "bottom-end", "bottom_right", "bottom-right", "bottomright" -> BOTTOM_END
            else -> fromName(raw)
        }
    }
}

/** Resolved on-screen display overlays (dimming + clock) shown by the keep-alive window. */
data class OverlayDisplay(
    val dimLevel: Int = 0,
    val clockEnabled: Boolean = false,
    val clockCorner: DisplayCorner = DisplayCorner.TOP_END,
    val clockColor: Int = 0,
    val clockSeconds: Boolean = false,
    val clock24Hour: Boolean = false,
    val clockSize: Int = 44,
) {
    /** Whether the overlay window needs to exist for these settings. */
    val active: Boolean get() = dimLevel > 0 || clockEnabled

    companion object {
        fun from(s: Settings) = OverlayDisplay(
            dimLevel = s.dimLevel.coerceIn(0, 95),
            clockEnabled = s.clockEnabled,
            clockCorner = DisplayCorner.fromName(s.clockCorner),
            clockColor = s.clockColor,
            clockSeconds = s.clockSeconds,
            clock24Hour = s.clock24Hour,
            clockSize = s.clockSize,
        )
    }
}

/** Default overlay auto-close timeout for fresh installs (0 = never). */
const val DEFAULT_AUTO_CLOSE_SECONDS = 10

/**
 * The volume hold fix's pause. 10 s is tvQuickActions' default for the same workaround, and 3 s was
 * measured too short on the VH21: gaps of 4–5 s between holds kept landing just after it ended.
 */
const val DEFAULT_VOLUME_HOLD_FIX_SECONDS = 10

/** Where the floating control overlay docks. Side positions are vertical; top/bottom horizontal. */
enum class OverlayPosition {
    RIGHT, LEFT, BOTTOM, TOP;

    val isVertical: Boolean get() = this == RIGHT || this == LEFT

    companion object {
        fun fromName(name: String?): OverlayPosition =
            entries.firstOrNull { it.name == name } ?: RIGHT
    }
}

/** Resolved visual appearance for the floating overlay bar. */
data class OverlayAppearance(
    val position: OverlayPosition = OverlayPosition.RIGHT,
    val cornerRadiusDp: Int = 22,
    val marginDp: Int = 32,
    val opacityPercent: Int = 95,
    val bgColor: Int = DEFAULT_OVERLAY_BG,
    val tileColor: Int = DEFAULT_OVERLAY_TILE,
    val accentColor: Int = DEFAULT_OVERLAY_ACCENT,
    val borderColor: Int = DEFAULT_OVERLAY_ACCENT,
    val borderEnabled: Boolean = true,
    val iconOnColor: Int = DEFAULT_OVERLAY_ICON_ON,
    val iconOffColor: Int = DEFAULT_OVERLAY_ICON_OFF,
    val focusColor: Int = DEFAULT_OVERLAY_ACCENT,
    val sizeScale: Int = DEFAULT_OVERLAY_SIZE,
    val animStyle: String = DEFAULT_OVERLAY_ANIM,
    val animSpeedMs: Int = DEFAULT_OVERLAY_ANIM_MS,
) {
    companion object {
        fun from(s: Settings) = OverlayAppearance(
            position = OverlayPosition.fromName(s.overlayPosition),
            cornerRadiusDp = s.overlayCornerRadius,
            marginDp = s.overlayMargin,
            opacityPercent = s.overlayOpacity,
            bgColor = s.overlayBgColor,
            tileColor = s.overlayTileColor,
            accentColor = s.overlayAccentColor,
            borderColor = s.overlayBorderColor,
            borderEnabled = s.overlayBorderEnabled,
            iconOnColor = s.overlayIconOnColor,
            iconOffColor = s.overlayIconOffColor,
            focusColor = s.overlayFocusColor,
            sizeScale = s.overlaySizeScale,
            animStyle = s.overlayAnimStyle,
            animSpeedMs = s.overlayAnimSpeedMs,
        )
    }
}
