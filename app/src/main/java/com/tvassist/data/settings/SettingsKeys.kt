package com.tvassist.data.settings

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

// Where SettingsStore keeps things: the two DataStore files and every preference key in them.
// The key NAMES are what is stored on users' TVs, so they cannot be renamed; only the vals can.

internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "tv_assist_settings")

/**
 * Credentials (HA URL + long-lived token) live in their own DataStore so this one file can be
 * excluded from Android auto-backup while every other setting still backs up to Google. Installs
 * from before the split kept these in [dataStore]; the migration copies them across on first read.
 */
internal val Context.credentialsStore: DataStore<Preferences> by preferencesDataStore(
    name = "tv_assist_credentials",
    produceMigrations = { ctx ->
        val urlKey = stringPreferencesKey("base_url")
        val tokenKey = stringPreferencesKey("token")
        listOf(object : DataMigration<Preferences> {
            override suspend fun shouldMigrate(currentData: Preferences): Boolean =
                currentData[urlKey] == null && currentData[tokenKey] == null
            override suspend fun migrate(currentData: Preferences): Preferences {
                val legacy = ctx.dataStore.data.first()
                val url = legacy[urlKey]
                val tok = legacy[tokenKey]
                if (url == null && tok == null) return currentData
                return currentData.toMutablePreferences().apply {
                    url?.let { this[urlKey] = it }
                    tok?.let { this[tokenKey] = it }
                }
            }
            override suspend fun cleanUp() {}
        })
    },
)

internal val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

internal val KEY_BASE_URL = stringPreferencesKey("base_url")
internal val KEY_TOKEN = stringPreferencesKey("token")
internal val KEY_VERIFY_SSL = booleanPreferencesKey("verify_ssl")
// Imported pool (JSON list of entity ids) the app tracks/loads.
internal val KEY_IMPORTED = stringPreferencesKey("imported_entity_ids")
// Ordered list (JSON) of sidebar entity ids; KEY_SIDEBAR_SET is the legacy set.
internal val KEY_SIDEBAR_ORDERED = stringPreferencesKey("sidebar_entity_ids")
internal val KEY_SIDEBAR_SET = stringSetPreferencesKey("sidebar_entities")
// Structured overlay layout (JSON OverlayLayout).
internal val KEY_OVERLAY_LAYOUT = stringPreferencesKey("overlay_layout")
// Per-entity overrides (JSON Map<entityId, EntityOverride>).
internal val KEY_OVERRIDES = stringPreferencesKey("entity_overrides")
internal val KEY_TRIGGER = intPreferencesKey("trigger_key_code")
internal val KEY_MIC = intPreferencesKey("mic_key_code")
internal val KEY_VOLUME_HOLD_FIX = booleanPreferencesKey("volume_hold_fix")
internal val KEY_VOLUME_HOLD_FIX_SECONDS = intPreferencesKey("volume_hold_fix_seconds")
internal val KEY_LAUNCHER_CHANNEL = booleanPreferencesKey("launcher_channel")

internal val KEY_ASSIST_MIC = stringPreferencesKey("assist_mic_id")
internal val KEY_ASSIST_PIPELINE = stringPreferencesKey("assist_pipeline_id")
internal val KEY_AUTO_CLOSE = intPreferencesKey("auto_close_seconds")
internal val KEY_OVERLAY_POSITION = stringPreferencesKey("overlay_position")
internal val KEY_OVERLAY_CORNER = intPreferencesKey("overlay_corner_radius")
internal val KEY_OVERLAY_MARGIN = intPreferencesKey("overlay_margin")
internal val KEY_OVERLAY_OPACITY = intPreferencesKey("overlay_opacity")
internal val KEY_OVERLAY_BG = intPreferencesKey("overlay_bg_color")
internal val KEY_OVERLAY_TILE = intPreferencesKey("overlay_tile_color")
internal val KEY_OVERLAY_ACCENT = intPreferencesKey("overlay_accent_color")
internal val KEY_OVERLAY_BORDER = intPreferencesKey("overlay_border_color")
internal val KEY_OVERLAY_BORDER_ON = booleanPreferencesKey("overlay_border_enabled")
internal val KEY_OVERLAY_ICON_ON = intPreferencesKey("overlay_icon_on_color")
internal val KEY_OVERLAY_ICON_OFF = intPreferencesKey("overlay_icon_off_color")
internal val KEY_OVERLAY_FOCUS = intPreferencesKey("overlay_focus_color")
internal val KEY_OVERLAY_SIZE = intPreferencesKey("overlay_size_scale")
internal val KEY_OVERLAY_ANIM = stringPreferencesKey("overlay_anim_style")
internal val KEY_OVERLAY_ANIM_MS = intPreferencesKey("overlay_anim_speed_ms")
internal val KEY_KEEP_ALIVE = booleanPreferencesKey("keep_alive")
internal val KEY_NOTIFY_ENABLED = booleanPreferencesKey("notifications_enabled")
internal val KEY_NOTIFY_PORT = intPreferencesKey("notification_port")
internal val KEY_NOTIFY_DURATION = intPreferencesKey("notification_default_duration")
internal val KEY_ENLARGE_TIMEOUT = intPreferencesKey("interactive_enlarge_timeout")
internal val KEY_NOTIFY_TOKEN = stringPreferencesKey("notification_token")
internal val KEY_STREAM_PLAYER = stringPreferencesKey("stream_player")
internal val KEY_MAPS_KEY = stringPreferencesKey("google_maps_key")
internal val KEY_MAP_STYLE = stringPreferencesKey("map_style")
internal val KEY_MAP_TRAFFIC = booleanPreferencesKey("map_traffic")
internal val KEY_MAP_PROVIDER = stringPreferencesKey("map_provider")
/** OpenStreetMap's light/dark (the field is `mapOsmDark`; the key predates the rename). */
internal val KEY_MAP_DARK = booleanPreferencesKey("map_dark")
internal val KEY_ANNOUNCE_ENABLED = booleanPreferencesKey("announce_enabled")
internal val KEY_ANNOUNCE_VOLUME = intPreferencesKey("announce_volume")
internal val KEY_ANNOUNCE_DUCK = stringPreferencesKey("announce_duck_mode")
internal val KEY_ANNOUNCE_LANG = stringPreferencesKey("announce_language")
internal val KEY_ANNOUNCE_SPEAK_MODE = stringPreferencesKey("announce_speak_mode")
internal val KEY_ANNOUNCE_SOUND_REPEAT = stringPreferencesKey("announce_sound_repeat")
internal val KEY_ANNOUNCE_SPEAK_REPEAT = stringPreferencesKey("announce_speak_repeat")
internal val KEY_ANNOUNCE_REPEAT_GAP = intPreferencesKey("announce_repeat_gap")
internal val KEY_COLLECT_LOGS = booleanPreferencesKey("collect_logs")
internal val KEY_PERSIST_LOGS = booleanPreferencesKey("persist_logs")
internal val KEY_DETAILED_LOGS_UNTIL = longPreferencesKey("detailed_logs_until")
internal val KEY_LOCAL_CAMERAS = stringPreferencesKey("local_cameras")
internal val KEY_MAP_CARDS = stringPreferencesKey("map_cards")
internal val KEY_FIXED_PILLS = stringPreferencesKey("fixed_pills")
internal val KEY_NOTIFICATIONS = stringPreferencesKey("persistent_notifications")
internal val KEY_DIM_LEVEL = intPreferencesKey("dim_level")
internal val KEY_CLOCK_ON = booleanPreferencesKey("clock_enabled")
internal val KEY_CLOCK_CORNER = stringPreferencesKey("clock_corner")
internal val KEY_CLOCK_COLOR = intPreferencesKey("clock_color")
internal val KEY_CLOCK_SECONDS = booleanPreferencesKey("clock_seconds")
internal val KEY_CLOCK_24H = booleanPreferencesKey("clock_24h")
internal val KEY_CLOCK_SIZE = intPreferencesKey("clock_size")
