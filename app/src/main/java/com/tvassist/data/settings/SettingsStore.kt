package com.tvassist.data.settings

import android.content.Context
import com.tvassist.data.notify.FixedPill
import com.tvassist.data.notify.TvNotification
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException

/**
 * Reads and writes the app's settings. The values are [Settings] (Settings.kt), their keys and the
 * DataStore files are in SettingsKeys.kt, the backup format is [SettingsBackup], and backup files
 * are read and written by [BackupFiles].
 */
class SettingsStore(private val context: Context) {

    private val backupFiles = BackupFiles(context)

    /**
     * True if the app may write backups to Download/USB. Android 10+ always may: those go through
     * MediaStore, which needs no permission for the app's own files. Android 9 and below need the
     * legacy WRITE_EXTERNAL_STORAGE runtime permission.
     *
     * Android 11+ used to be asked for "All files access" (MANAGE_EXTERNAL_STORAGE) here. Nothing
     * has needed it since backups moved to MediaStore, so the permission was removed (2026-12-02):
     * it is the one scanners and the Play Store flag hardest, and declaring it unused was all cost.
     */
    fun hasStorageAccess(): Boolean =
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q ||
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED


    val settings: Flow<Settings> = combine(
        context.dataStore.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e },
        context.credentialsStore.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e },
    ) { prefs, creds ->
            Settings(
                // Credentials come from their own (backup-excluded) store; fall back to the legacy
                // location so installs from before the split keep working until they're migrated.
                baseUrl = creds[KEY_BASE_URL] ?: prefs[KEY_BASE_URL] ?: "",
                token = SecretCrypto.decrypt(creds[KEY_TOKEN] ?: prefs[KEY_TOKEN] ?: ""),
                verifySsl = prefs[KEY_VERIFY_SSL] ?: true,
                importedEntityIds = readImportedIds(prefs),
                sidebarEntityIds = readSidebarIds(prefs),
                overlayLayout = readLayout(prefs),
                entityOverrides = readOverrides(prefs),
                triggerKeyCode = prefs[KEY_TRIGGER] ?: 0,
                micKeyCode = prefs[KEY_MIC] ?: 0,
                volumeHoldFix = prefs[KEY_VOLUME_HOLD_FIX] ?: false,
                volumeHoldFixSeconds = prefs[KEY_VOLUME_HOLD_FIX_SECONDS] ?: DEFAULT_VOLUME_HOLD_FIX_SECONDS,
                launcherChannel = prefs[KEY_LAUNCHER_CHANNEL] ?: false,

                assistMicId = prefs[KEY_ASSIST_MIC] ?: "",
                assistPipelineId = prefs[KEY_ASSIST_PIPELINE] ?: "",
                autoCloseSeconds = prefs[KEY_AUTO_CLOSE] ?: DEFAULT_AUTO_CLOSE_SECONDS,
                overlayPosition = prefs[KEY_OVERLAY_POSITION] ?: OverlayPosition.RIGHT.name,
                overlayCornerRadius = prefs[KEY_OVERLAY_CORNER] ?: 22,
                overlayMargin = prefs[KEY_OVERLAY_MARGIN] ?: 32,
                overlayOpacity = prefs[KEY_OVERLAY_OPACITY] ?: 95,
                overlayBgColor = prefs[KEY_OVERLAY_BG] ?: DEFAULT_OVERLAY_BG,
                overlayTileColor = prefs[KEY_OVERLAY_TILE] ?: DEFAULT_OVERLAY_TILE,
                overlayAccentColor = prefs[KEY_OVERLAY_ACCENT] ?: DEFAULT_OVERLAY_ACCENT,
                overlayBorderColor = prefs[KEY_OVERLAY_BORDER] ?: DEFAULT_OVERLAY_ACCENT,
                overlayBorderEnabled = prefs[KEY_OVERLAY_BORDER_ON] ?: true,
                overlayIconOnColor = prefs[KEY_OVERLAY_ICON_ON] ?: DEFAULT_OVERLAY_ICON_ON,
                overlayIconOffColor = prefs[KEY_OVERLAY_ICON_OFF] ?: DEFAULT_OVERLAY_ICON_OFF,
                overlayFocusColor = prefs[KEY_OVERLAY_FOCUS] ?: DEFAULT_OVERLAY_ACCENT,
                overlaySizeScale = prefs[KEY_OVERLAY_SIZE] ?: DEFAULT_OVERLAY_SIZE,
                overlayAnimStyle = prefs[KEY_OVERLAY_ANIM] ?: DEFAULT_OVERLAY_ANIM,
                overlayAnimSpeedMs = prefs[KEY_OVERLAY_ANIM_MS] ?: DEFAULT_OVERLAY_ANIM_MS,
                keepAlive = prefs[KEY_KEEP_ALIVE] ?: true,
                notificationsEnabled = prefs[KEY_NOTIFY_ENABLED] ?: false,
                notificationPort = prefs[KEY_NOTIFY_PORT] ?: 8455,
                notificationDefaultDuration = prefs[KEY_NOTIFY_DURATION] ?: 8,
                interactiveEnlargeTimeout = prefs[KEY_ENLARGE_TIMEOUT] ?: 0,
                notificationToken = SecretCrypto.decrypt(prefs[KEY_NOTIFY_TOKEN] ?: ""),
                streamPlayer = prefs[KEY_STREAM_PLAYER] ?: "auto",
                googleMapsApiKey = SecretCrypto.decrypt(prefs[KEY_MAPS_KEY] ?: ""),
                mapStyle = prefs[KEY_MAP_STYLE] ?: "roadmap",
                mapTraffic = prefs[KEY_MAP_TRAFFIC] ?: false,
                mapProvider = prefs[KEY_MAP_PROVIDER] ?: "",
                mapOsmDark = prefs[KEY_MAP_DARK] ?: true,
                announceEnabled = prefs[KEY_ANNOUNCE_ENABLED] ?: true,
                announceVolume = prefs[KEY_ANNOUNCE_VOLUME] ?: 100,
                announceDuckMode = prefs[KEY_ANNOUNCE_DUCK] ?: "duck",
                announceLanguage = prefs[KEY_ANNOUNCE_LANG] ?: "",
                announceSpeakMode = prefs[KEY_ANNOUNCE_SPEAK_MODE] ?: "both",
                announceSoundRepeat = prefs[KEY_ANNOUNCE_SOUND_REPEAT] ?: "once",
                announceSpeakRepeat = prefs[KEY_ANNOUNCE_SPEAK_REPEAT] ?: "once",
                announceRepeatGap = prefs[KEY_ANNOUNCE_REPEAT_GAP] ?: 2,
                collectLogs = prefs[KEY_COLLECT_LOGS] ?: true,
                persistLogs = prefs[KEY_PERSIST_LOGS] ?: false,
                detailedLogsUntil = prefs[KEY_DETAILED_LOGS_UNTIL] ?: 0L,
                localCameras = readLocalCameras(prefs),
                mapCards = readMapCards(prefs),
                dimLevel = prefs[KEY_DIM_LEVEL] ?: 0,
                clockEnabled = prefs[KEY_CLOCK_ON] ?: false,
                clockCorner = prefs[KEY_CLOCK_CORNER] ?: DisplayCorner.TOP_END.name,
                clockColor = prefs[KEY_CLOCK_COLOR] ?: 0,
                clockSeconds = prefs[KEY_CLOCK_SECONDS] ?: false,
                clock24Hour = prefs[KEY_CLOCK_24H] ?: false,
                clockSize = prefs[KEY_CLOCK_SIZE] ?: 44,
            )
        }

    /** Reads the ordered sidebar list, falling back to (and migrating from) the old set. */
    private fun readSidebarIds(prefs: Preferences): List<String> {
        prefs[KEY_SIDEBAR_ORDERED]?.let {
            return runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }
                .getOrDefault(emptyList())
        }
        return prefs[KEY_SIDEBAR_SET]?.toList() ?: emptyList()
    }

    /** Imported pool; seeds from the sidebar list for users upgrading from before import existed. */
    private fun readImportedIds(prefs: Preferences): List<String> {
        prefs[KEY_IMPORTED]?.let {
            return runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }
                .getOrDefault(emptyList())
        }
        return readSidebarIds(prefs) // migration: existing sidebar entities become imported
    }

    /** Reads the overlay layout, migrating from the legacy flat sidebar list if absent. */
    private fun readLayout(prefs: Preferences): OverlayLayout {
        prefs[KEY_OVERLAY_LAYOUT]?.let {
            return runCatching { OverlayLayout.decodeStored(json, json.parseToJsonElement(it)) }
                .getOrElse { OverlayLayout.fromFlat(readSidebarIds(prefs)) }
        }
        return OverlayLayout.fromFlat(readSidebarIds(prefs))
    }

    suspend fun setOverlayLayout(layout: OverlayLayout) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_LAYOUT] = json.encodeToString(OverlayLayout.serializer(), layout)
        }
    }

    /**
     * Atomically read-modify-write the overlay layout. [transform] runs INSIDE the DataStore edit, so
     * it always sees the freshest persisted layout and rapid successive edits compose instead of
     * racing (unlike reading the async settings flow, applying, then writing — where the second edit
     * reads stale state and clobbers the first). Same atomicity as [toggleImportedEntity].
     */
    suspend fun updateOverlayLayout(transform: (OverlayLayout) -> OverlayLayout) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_LAYOUT] =
                json.encodeToString(OverlayLayout.serializer(), transform(readLayout(prefs)))
        }
    }

    private val overridesSerializer = MapSerializer(String.serializer(), EntityOverride.serializer())
    private val localCamerasSerializer = ListSerializer(LocalCamera.serializer())
    private val mapCardsSerializer = ListSerializer(MapCard.serializer())
    private val fixedPillsSerializer = ListSerializer(FixedPill.serializer())
    private val notificationsSerializer = ListSerializer(TvNotification.serializer())

    /** Read the persisted pinned pills (survive reboots), or empty. */
    suspend fun readFixedPills(): List<FixedPill> {
        val raw = context.dataStore.data.first()[KEY_FIXED_PILLS] ?: return emptyList()
        return runCatching { json.decodeFromString(fixedPillsSerializer, raw) }.getOrDefault(emptyList())
    }

    /** Replace the persisted pinned-pill list. */
    suspend fun writeFixedPills(pills: List<FixedPill>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FIXED_PILLS] = json.encodeToString(fixedPillsSerializer, pills)
        }
    }

    /** Read the persisted persistent (duration-0) notifications, or empty. */
    suspend fun readPersistentNotifications(): List<TvNotification> {
        val raw = context.dataStore.data.first()[KEY_NOTIFICATIONS] ?: return emptyList()
        return runCatching { json.decodeFromString(notificationsSerializer, raw) }.getOrDefault(emptyList())
    }

    /** Replace the persisted persistent-notification list. */
    suspend fun writePersistentNotifications(items: List<TvNotification>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_NOTIFICATIONS] = json.encodeToString(notificationsSerializer, items)
        }
    }

    private fun readLocalCameras(prefs: Preferences): List<LocalCamera> {
        val raw = prefs[KEY_LOCAL_CAMERAS] ?: return emptyList()
        return runCatching { json.decodeFromString(localCamerasSerializer, raw) }.getOrDefault(emptyList())
    }

    private fun readMapCards(prefs: Preferences): List<MapCard> {
        val raw = prefs[KEY_MAP_CARDS] ?: return emptyList()
        return runCatching { json.decodeFromString(mapCardsSerializer, raw) }.getOrDefault(emptyList())
    }

    /** Add or update a map card by id (atomic). */
    suspend fun saveMapCard(card: MapCard) {
        context.dataStore.edit { prefs ->
            val list = readMapCards(prefs).toMutableList()
            val i = list.indexOfFirst { it.id == card.id }
            if (i >= 0) list[i] = card else list.add(card)
            prefs[KEY_MAP_CARDS] = json.encodeToString(mapCardsSerializer, list)
        }
    }

    suspend fun deleteMapCard(id: String) {
        context.dataStore.edit { prefs ->
            val list = readMapCards(prefs).filterNot { it.id == id }
            prefs[KEY_MAP_CARDS] = json.encodeToString(mapCardsSerializer, list)
        }
    }

    /** Replace the whole local-camera list. */
    suspend fun setLocalCameras(cameras: List<LocalCamera>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LOCAL_CAMERAS] = json.encodeToString(localCamerasSerializer, cameras)
        }
    }

    /** Add or update a local camera by id (atomic). */
    suspend fun saveLocalCamera(camera: LocalCamera) {
        context.dataStore.edit { prefs ->
            val list = readLocalCameras(prefs).toMutableList()
            val i = list.indexOfFirst { it.id == camera.id }
            if (i >= 0) list[i] = camera else list.add(camera)
            prefs[KEY_LOCAL_CAMERAS] = json.encodeToString(localCamerasSerializer, list)
        }
    }

    suspend fun deleteLocalCamera(id: String) {
        context.dataStore.edit { prefs ->
            val list = readLocalCameras(prefs).filterNot { it.id == id }
            prefs[KEY_LOCAL_CAMERAS] = json.encodeToString(localCamerasSerializer, list)
        }
    }

    private fun readOverrides(prefs: Preferences): Map<String, EntityOverride> {
        val raw = prefs[KEY_OVERRIDES] ?: return emptyMap()
        return runCatching { json.decodeFromString(overridesSerializer, raw) }.getOrDefault(emptyMap())
    }

    /** Stores (or, if all fields are default, removes) the override for one entity. */
    suspend fun setEntityOverride(override: EntityOverride) {
        context.dataStore.edit { prefs ->
            val map = readOverrides(prefs).toMutableMap()
            val isEmpty = override.name.isBlank() && override.icon.isBlank() &&
                override.singlePress == PressAction.DEFAULT && override.longPress == PressAction.DEFAULT &&
                override.doublePress == PressAction.NONE &&
                override.displayState == DisplayState.AUTO
            if (isEmpty) map.remove(override.entityId) else map[override.entityId] = override
            prefs[KEY_OVERRIDES] = json.encodeToString(overridesSerializer, map)
        }
    }

    suspend fun setImportedEntities(entityIds: List<String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_IMPORTED] = json.encodeToString(ListSerializer(String.serializer()), entityIds)
        }
    }

    /** Atomically add an entity to the imported pool if absent (a no-op if already there). Checking
     *  inside the edit avoids a stale-read race that could otherwise toggle an already-imported entity off. */
    suspend fun ensureImportedEntity(entityId: String) {
        context.dataStore.edit { prefs ->
            val imported = readImportedIds(prefs)
            if (entityId !in imported) {
                prefs[KEY_IMPORTED] =
                    json.encodeToString(ListSerializer(String.serializer()), imported + entityId)
            }
        }
    }

    /** Atomically add/remove an entity from the imported pool (and drop it from the overlay
     *  selection when removed). Atomic so rapid taps can't race. */
    suspend fun toggleImportedEntity(entityId: String) {
        context.dataStore.edit { prefs ->
            val imported = readImportedIds(prefs).toMutableList()
            if (imported.remove(entityId)) {
                val sidebar = readSidebarIds(prefs).filterNot { it == entityId }
                prefs[KEY_SIDEBAR_ORDERED] =
                    json.encodeToString(ListSerializer(String.serializer()), sidebar)
            } else {
                imported.add(entityId)
            }
            prefs[KEY_IMPORTED] =
                json.encodeToString(ListSerializer(String.serializer()), imported)
        }
    }

    /**
     * Throws [SecretStorageException] if the token cannot be encrypted, having written nothing.
     * Encrypted *before* the edit, not inside it, so a failure cannot leave half a write behind.
     */
    suspend fun setConnection(baseUrl: String, token: String) {
        val sealed = SecretCrypto.encrypt(token)
        context.credentialsStore.edit { creds ->
            creds[KEY_BASE_URL] = baseUrl
            creds[KEY_TOKEN] = sealed
        }
        // Drop any legacy plaintext copy from the backed-up settings store.
        context.dataStore.edit { prefs ->
            prefs.remove(KEY_BASE_URL)
            prefs.remove(KEY_TOKEN)
        }
    }

    /**
     * Verify the HA TLS certificate. Stored in the plain settings store (not credentials) — it's a
     * preference, not a secret — so it rides along in backup/restore.
     */
    suspend fun setVerifySsl(on: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_VERIFY_SSL] = on }
    }

    suspend fun setTriggerKeyCode(keyCode: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_TRIGGER] = keyCode }
    }

    suspend fun setMicKeyCode(keyCode: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_MIC] = keyCode }
    }

    suspend fun setVolumeHoldFix(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_VOLUME_HOLD_FIX] = enabled }
    }

    suspend fun setVolumeHoldFixSeconds(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_VOLUME_HOLD_FIX_SECONDS] = seconds }
    }

    suspend fun setLauncherChannel(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_LAUNCHER_CHANNEL] = enabled }
    }



    suspend fun setAssistMicId(micKey: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ASSIST_MIC] = micKey }
    }

    suspend fun setAssistPipelineId(pipelineId: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ASSIST_PIPELINE] = pipelineId }
    }

    suspend fun setAutoCloseSeconds(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_AUTO_CLOSE] = seconds }
    }

    suspend fun setOverlayPosition(position: OverlayPosition) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_POSITION] = position.name }
    }

    suspend fun setOverlayCornerRadius(dp: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_CORNER] = dp }
    }

    suspend fun setOverlayMargin(dp: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_MARGIN] = dp }
    }

    suspend fun setOverlayOpacity(percent: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_OPACITY] = percent }
    }

    suspend fun setOverlaySizeScale(percent: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_SIZE] = percent }
    }

    suspend fun setOverlayAnimStyle(style: String) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_ANIM] = style }
    }

    suspend fun setOverlayAnimSpeedMs(ms: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_ANIM_MS] = ms }
    }

    /** Reset every overlay appearance/motion setting (shape, size, colors, motion) to defaults. */
    suspend fun resetAppearance() {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_POSITION] = OverlayPosition.RIGHT.name
            prefs[KEY_OVERLAY_CORNER] = 22
            prefs[KEY_OVERLAY_MARGIN] = 32
            prefs[KEY_OVERLAY_OPACITY] = 95
            prefs[KEY_OVERLAY_SIZE] = DEFAULT_OVERLAY_SIZE
            prefs[KEY_OVERLAY_ANIM] = DEFAULT_OVERLAY_ANIM
            prefs[KEY_OVERLAY_ANIM_MS] = DEFAULT_OVERLAY_ANIM_MS
            prefs[KEY_OVERLAY_BG] = DEFAULT_OVERLAY_BG
            prefs[KEY_OVERLAY_TILE] = DEFAULT_OVERLAY_TILE
            prefs[KEY_OVERLAY_ACCENT] = DEFAULT_OVERLAY_ACCENT
            prefs[KEY_OVERLAY_BORDER] = DEFAULT_OVERLAY_ACCENT
            prefs[KEY_OVERLAY_BORDER_ON] = true
            prefs[KEY_OVERLAY_ICON_ON] = DEFAULT_OVERLAY_ICON_ON
            prefs[KEY_OVERLAY_ICON_OFF] = DEFAULT_OVERLAY_ICON_OFF
            prefs[KEY_OVERLAY_FOCUS] = DEFAULT_OVERLAY_ACCENT
        }
    }

    suspend fun setOverlayBgColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_BG] = argb }
    }

    suspend fun setOverlayTileColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_TILE] = argb }
    }

    suspend fun setOverlayAccentColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_ACCENT] = argb }
    }

    suspend fun setOverlayBorderColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_BORDER] = argb }
    }

    suspend fun setOverlayBorderEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_BORDER_ON] = enabled }
    }

    suspend fun setOverlayIconOnColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_ICON_ON] = argb }
    }

    suspend fun setOverlayIconOffColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_ICON_OFF] = argb }
    }

    suspend fun setOverlayFocusColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_OVERLAY_FOCUS] = argb }
    }

    suspend fun setKeepAlive(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_KEEP_ALIVE] = enabled }
    }

    suspend fun setAnnounceEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_ENABLED] = enabled }
    }

    suspend fun setAnnounceVolume(volume: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_VOLUME] = volume.coerceIn(0, 100) }
    }

    suspend fun setAnnounceDuckMode(mode: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_DUCK] = mode }
    }

    suspend fun setAnnounceLanguage(language: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_LANG] = language.trim() }
    }

    suspend fun setAnnounceSpeakMode(mode: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_SPEAK_MODE] = mode }
    }

    suspend fun setAnnounceSoundRepeat(mode: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_SOUND_REPEAT] = mode }
    }

    suspend fun setAnnounceSpeakRepeat(mode: String) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_SPEAK_REPEAT] = mode }
    }

    suspend fun setAnnounceRepeatGap(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_ANNOUNCE_REPEAT_GAP] = seconds.coerceIn(0, 60) }
    }

    suspend fun setCollectLogs(on: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_COLLECT_LOGS] = on }
    }

    suspend fun setPersistLogs(on: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_PERSIST_LOGS] = on }
    }

    /** Epoch ms detailed logging ends at, or 0 to turn it off now. */
    suspend fun setDetailedLogsUntil(untilMs: Long) {
        context.dataStore.edit { prefs -> prefs[KEY_DETAILED_LOGS_UNTIL] = untilMs }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_NOTIFY_ENABLED] = enabled }
    }

    suspend fun setNotificationDefaultDuration(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_NOTIFY_DURATION] = seconds }
    }

    suspend fun setInteractiveEnlargeTimeout(seconds: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_ENLARGE_TIMEOUT] = seconds.coerceIn(0, 3600) }
    }

    /** Throws [SecretStorageException], writing nothing, if the token cannot be encrypted. */
    suspend fun setNotificationToken(token: String) {
        val sealed = SecretCrypto.encrypt(token.trim())
        context.dataStore.edit { prefs -> prefs[KEY_NOTIFY_TOKEN] = sealed }
    }

    /** Throws [SecretStorageException], writing nothing, if the key cannot be encrypted. */
    suspend fun setGoogleMapsApiKey(key: String) {
        val sealed = SecretCrypto.encrypt(key.trim())
        context.dataStore.edit { prefs -> prefs[KEY_MAPS_KEY] = sealed }
    }

    suspend fun setMapStyle(style: String) {
        context.dataStore.edit { prefs -> prefs[KEY_MAP_STYLE] = style }
    }

    suspend fun setMapTraffic(on: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_MAP_TRAFFIC] = on }
    }

    suspend fun setMapProvider(key: String) {
        context.dataStore.edit { prefs -> prefs[KEY_MAP_PROVIDER] = key }
    }

    suspend fun setMapOsmDark(on: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_MAP_DARK] = on }
    }

    suspend fun setStreamPlayer(player: String) {
        context.dataStore.edit { prefs -> prefs[KEY_STREAM_PLAYER] = player }
    }

    suspend fun setDimLevel(level: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_DIM_LEVEL] = level.coerceIn(0, 95) }
    }

    suspend fun setClockEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_ON] = enabled }
    }

    suspend fun setClockCorner(corner: DisplayCorner) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_CORNER] = corner.name }
    }

    suspend fun setClockColor(argb: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_COLOR] = argb }
    }

    suspend fun setClockSeconds(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_SECONDS] = enabled }
    }

    suspend fun setClock24Hour(enabled: Boolean) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_24H] = enabled }
    }

    suspend fun setClockSize(sp: Int) {
        context.dataStore.edit { prefs -> prefs[KEY_CLOCK_SIZE] = sp.coerceIn(16, 120) }
    }

    /** Applies a remote `/set/overlay` push (TvOverlay-compatible field names) in one write. */
    suspend fun applyOverlayCommand(fields: Map<String, String>) {
        context.dataStore.edit { prefs ->
            (fields["dim"] ?: fields["overlayVisibility"])?.toIntOrNull()?.let {
                prefs[KEY_DIM_LEVEL] = it.coerceIn(0, 95)
            }
            (fields["clock"] ?: fields["clockOverlayVisibility"])?.let { raw ->
                val on = raw.toBooleanStrictOrNull() ?: (raw.toIntOrNull()?.let { it > 0 })
                if (on != null) prefs[KEY_CLOCK_ON] = on
            }
            (fields["corner"] ?: fields["hotCorner"])?.let {
                prefs[KEY_CLOCK_CORNER] = DisplayCorner.fromAny(it).name
            }
        }
    }

    /** Apply a whole color theme at once (one atomic write). */
    suspend fun applyOverlayColors(
        bg: Int, tile: Int, accent: Int, border: Int, borderOn: Boolean, iconOn: Int, iconOff: Int, focus: Int,
    ) {
        context.dataStore.edit { prefs ->
            prefs[KEY_OVERLAY_BG] = bg
            prefs[KEY_OVERLAY_TILE] = tile
            prefs[KEY_OVERLAY_ACCENT] = accent
            prefs[KEY_OVERLAY_BORDER] = border
            prefs[KEY_OVERLAY_BORDER_ON] = borderOn
            prefs[KEY_OVERLAY_ICON_ON] = iconOn
            prefs[KEY_OVERLAY_ICON_OFF] = iconOff
            prefs[KEY_OVERLAY_FOCUS] = focus
        }
    }

    /** Backups at [location], newest first, for the restore picker. */
    suspend fun listBackups(location: BackupLocation): List<BackupInfo> =
        withContext(Dispatchers.IO) { backupFiles.list(location) }

    /** Deletes the backup at [path]. Returns true if it was removed. */
    suspend fun deleteBackup(path: String): Boolean =
        withContext(Dispatchers.IO) { backupFiles.delete(path) }

    /** App-private file holding the setup console's persisted self-signed TLS keystore. */
    fun tlsKeystoreFile(): File = File(context.filesDir, "tv_setup_cert.p12")

    /**
     * Writes settings to a timestamped file at [location]; [includeSecrets] keeps HA token + API keys.
     * Returns the written file's absolute path, or a failure describing why it couldn't be written.
     */
    suspend fun exportBackup(
        location: BackupLocation,
        includeSecrets: Boolean,
        passphrase: String = "",
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val text = json.encodeToString(SettingsBackup.serializer(), buildBackup(includeSecrets, passphrase))
            // File/USB enumeration + write are blocking; keep them off the (Main) caller thread.
            backupFiles.write(text, location)
        }

    /** The backup as JSON text (for the web console to download), without writing a file. */
    suspend fun exportBackupText(includeSecrets: Boolean, passphrase: String = ""): String =
        json.encodeToString(SettingsBackup.serializer(), buildBackup(includeSecrets, passphrase))

    /** Suggested filename for a downloaded backup (app + TV model + timestamp). */
    fun backupFileName(): String = backupFiles.newBackupName()

    private suspend fun buildBackup(includeSecrets: Boolean, passphrase: String): SettingsBackup {
        val s = settings.first()
        // A secret is dropped when not included; encrypted with the passphrase when one is given; only
        // left plaintext if the caller opts into secrets without a passphrase (the UI requires one).
        fun secret(value: String): String = when {
            !includeSecrets -> ""
            passphrase.isNotEmpty() -> BackupCrypto.encrypt(value, passphrase)
            else -> value
        }
        return SettingsBackup(
            baseUrl = s.baseUrl, token = secret(s.token), verifySsl = s.verifySsl,
            importedEntityIds = s.importedEntityIds, sidebarEntityIds = s.sidebarEntityIds,
            overlayLayout = s.overlayLayout, entityOverrides = s.entityOverrides,
            triggerKeyCode = s.triggerKeyCode, micKeyCode = s.micKeyCode,
            volumeHoldFix = s.volumeHoldFix, volumeHoldFixSeconds = s.volumeHoldFixSeconds,
            launcherChannel = s.launcherChannel,
            assistMicId = s.assistMicId,
            assistPipelineId = s.assistPipelineId,
            autoCloseSeconds = s.autoCloseSeconds,
            overlayPosition = s.overlayPosition, overlayCornerRadius = s.overlayCornerRadius,
            overlayMargin = s.overlayMargin, overlayOpacity = s.overlayOpacity,
            overlayBgColor = s.overlayBgColor, overlayTileColor = s.overlayTileColor,
            overlayAccentColor = s.overlayAccentColor, overlayBorderColor = s.overlayBorderColor,
            overlayBorderEnabled = s.overlayBorderEnabled, overlayIconOnColor = s.overlayIconOnColor,
            overlayIconOffColor = s.overlayIconOffColor, overlayFocusColor = s.overlayFocusColor,
            overlaySizeScale = s.overlaySizeScale, overlayAnimStyle = s.overlayAnimStyle,
            overlayAnimSpeedMs = s.overlayAnimSpeedMs,
            dimLevel = s.dimLevel, clockEnabled = s.clockEnabled, clockCorner = s.clockCorner,
            clockColor = s.clockColor, clockSeconds = s.clockSeconds, clock24Hour = s.clock24Hour,
            clockSize = s.clockSize, localCameras = s.localCameras, mapCards = s.mapCards,
            keepAlive = s.keepAlive, notificationsEnabled = s.notificationsEnabled,
            notificationPort = s.notificationPort, notificationDefaultDuration = s.notificationDefaultDuration,
            interactiveEnlargeTimeout = s.interactiveEnlargeTimeout,
            notificationToken = secret(s.notificationToken), streamPlayer = s.streamPlayer,
            googleMapsApiKey = secret(s.googleMapsApiKey), mapStyle = s.mapStyle, mapTraffic = s.mapTraffic,
            mapProvider = s.mapProvider, mapOsmDark = s.mapOsmDark,
            announceEnabled = s.announceEnabled, announceVolume = s.announceVolume,
            announceDuckMode = s.announceDuckMode, announceLanguage = s.announceLanguage,
            announceSpeakMode = s.announceSpeakMode,
            announceSoundRepeat = s.announceSoundRepeat, announceSpeakRepeat = s.announceSpeakRepeat,
            announceRepeatGap = s.announceRepeatGap,
            collectLogs = s.collectLogs, persistLogs = s.persistLogs,
        )
    }

    /** Reads the newest backup at [location] and applies it to settings. */
    suspend fun importBackup(location: BackupLocation): Result<SettingsBackup> {
        // listBackups already returns newest-first and covers both file- and MediaStore-backed locations.
        val newest = listBackups(location).firstOrNull()
            ?: return Result.failure(IOException("No backup found at ${location.label}"))
        return restoreFromFile(newest.path)
    }

    /**
     * Reads the backup at [path] (a file path or content:// URI) and applies it. [passphrase] decrypts
     * secret fields that were encrypted at backup time; plaintext/older backups ignore it, and encrypted
     * secrets with a wrong/blank passphrase are simply dropped (the rest of the backup still restores).
     */
    suspend fun restoreFromFile(path: String, passphrase: String = ""): Result<SettingsBackup> = withContext(Dispatchers.IO) {
        val raw = backupFiles.read(path).getOrElse { return@withContext Result.failure(it) }
        restoreFromText(raw, passphrase)
    }

    /** Restores directly from backup JSON [text] (e.g. pasted/uploaded via the web console). */
    suspend fun restoreFromText(text: String, passphrase: String = ""): Result<SettingsBackup> = withContext(Dispatchers.IO) {
      try {
        run {
            // Tolerate a UTF-8 BOM that some editors prepend.
            val cleaned = text.removePrefix("\uFEFF")
            val tree = json.parseToJsonElement(cleaned)
            // The layout goes through the same translation as a stored one: a 1.1.5 backup's tiles
            // are in the old style vocabulary, and decoding it as a plain field would stamp it with
            // the current [OverlayLayout.styleVersion] default and skip that.
            val backup = json.decodeFromJsonElement(SettingsBackup.serializer(), tree).let { b ->
                val stored = (tree as? JsonObject)?.get("overlayLayout")
                if (stored is JsonObject) b.copy(overlayLayout = OverlayLayout.decodeStored(json, stored)) else b
            }
            // Decrypt any passphrase-encrypted secrets (plaintext values pass through; a bad/blank
            // passphrase on an encrypted value yields "" so the rest of the restore still succeeds).
            val haToken = BackupCrypto.decrypt(backup.token, passphrase) ?: ""
            val notifToken = BackupCrypto.decrypt(backup.notificationToken, passphrase) ?: ""
            val mapsKey = BackupCrypto.decrypt(backup.googleMapsApiKey, passphrase) ?: ""
            // All three sealed before anything is written: the restore below is two separate edits,
            // and a Keystore failure between them used to leave the credentials restored and the
            // rest not. Now a failure here fails the restore with nothing changed.
            val sealedToken = SecretCrypto.encrypt(haToken)
            val sealedNotif = SecretCrypto.encrypt(notifToken)
            val sealedMaps = SecretCrypto.encrypt(mapsKey)
            context.credentialsStore.edit { creds ->
                creds[KEY_BASE_URL] = backup.baseUrl
                creds[KEY_TOKEN] = sealedToken
            }
            context.dataStore.edit { prefs ->
                prefs.remove(KEY_BASE_URL)
                prefs.remove(KEY_TOKEN)
                prefs[KEY_VERIFY_SSL] = backup.verifySsl
                prefs[KEY_IMPORTED] =
                    json.encodeToString(ListSerializer(String.serializer()), backup.importedEntityIds)
                prefs[KEY_SIDEBAR_ORDERED] =
                    json.encodeToString(ListSerializer(String.serializer()), backup.sidebarEntityIds)
                prefs[KEY_OVERLAY_LAYOUT] =
                    json.encodeToString(OverlayLayout.serializer(), backup.overlayLayout)
                prefs[KEY_OVERRIDES] =
                    json.encodeToString(overridesSerializer, backup.entityOverrides)
                prefs[KEY_TRIGGER] = backup.triggerKeyCode
                prefs[KEY_MIC] = backup.micKeyCode
                prefs[KEY_VOLUME_HOLD_FIX] = backup.volumeHoldFix
                prefs[KEY_VOLUME_HOLD_FIX_SECONDS] = backup.volumeHoldFixSeconds
                prefs[KEY_LAUNCHER_CHANNEL] = backup.launcherChannel

                prefs[KEY_ASSIST_MIC] = backup.assistMicId
                prefs[KEY_ASSIST_PIPELINE] = backup.assistPipelineId
                prefs[KEY_AUTO_CLOSE] = backup.autoCloseSeconds
                prefs[KEY_OVERLAY_POSITION] = backup.overlayPosition
                prefs[KEY_OVERLAY_CORNER] = backup.overlayCornerRadius
                prefs[KEY_OVERLAY_MARGIN] = backup.overlayMargin
                prefs[KEY_OVERLAY_OPACITY] = backup.overlayOpacity
                prefs[KEY_OVERLAY_BG] = backup.overlayBgColor
                prefs[KEY_OVERLAY_TILE] = backup.overlayTileColor
                prefs[KEY_OVERLAY_ACCENT] = backup.overlayAccentColor
                prefs[KEY_OVERLAY_BORDER] = backup.overlayBorderColor
                prefs[KEY_OVERLAY_BORDER_ON] = backup.overlayBorderEnabled
                prefs[KEY_OVERLAY_ICON_ON] = backup.overlayIconOnColor
                prefs[KEY_OVERLAY_ICON_OFF] = backup.overlayIconOffColor
                prefs[KEY_OVERLAY_FOCUS] = backup.overlayFocusColor
                prefs[KEY_OVERLAY_SIZE] = backup.overlaySizeScale
                prefs[KEY_OVERLAY_ANIM] = backup.overlayAnimStyle
                prefs[KEY_OVERLAY_ANIM_MS] = backup.overlayAnimSpeedMs
                prefs[KEY_DIM_LEVEL] = backup.dimLevel
                prefs[KEY_CLOCK_ON] = backup.clockEnabled
                prefs[KEY_CLOCK_CORNER] = backup.clockCorner
                prefs[KEY_CLOCK_COLOR] = backup.clockColor
                prefs[KEY_CLOCK_SECONDS] = backup.clockSeconds
                prefs[KEY_CLOCK_24H] = backup.clock24Hour
                prefs[KEY_CLOCK_SIZE] = backup.clockSize
                prefs[KEY_LOCAL_CAMERAS] = json.encodeToString(localCamerasSerializer, backup.localCameras)
                prefs[KEY_MAP_CARDS] = json.encodeToString(mapCardsSerializer, backup.mapCards)
                prefs[KEY_KEEP_ALIVE] = backup.keepAlive
                prefs[KEY_NOTIFY_ENABLED] = backup.notificationsEnabled
                prefs[KEY_NOTIFY_PORT] = backup.notificationPort
                prefs[KEY_NOTIFY_DURATION] = backup.notificationDefaultDuration
                prefs[KEY_ENLARGE_TIMEOUT] = backup.interactiveEnlargeTimeout
                prefs[KEY_NOTIFY_TOKEN] = sealedNotif
                prefs[KEY_STREAM_PLAYER] = backup.streamPlayer
                prefs[KEY_MAPS_KEY] = sealedMaps
                prefs[KEY_MAP_STYLE] = backup.mapStyle
                prefs[KEY_MAP_TRAFFIC] = backup.mapTraffic
                prefs[KEY_MAP_PROVIDER] = backup.mapProvider
                prefs[KEY_MAP_DARK] = backup.mapOsmDark
                prefs[KEY_ANNOUNCE_ENABLED] = backup.announceEnabled
                prefs[KEY_ANNOUNCE_VOLUME] = backup.announceVolume
                prefs[KEY_ANNOUNCE_DUCK] = backup.announceDuckMode
                prefs[KEY_ANNOUNCE_LANG] = backup.announceLanguage
                prefs[KEY_ANNOUNCE_SPEAK_MODE] = backup.announceSpeakMode
                prefs[KEY_ANNOUNCE_SOUND_REPEAT] = backup.announceSoundRepeat
                prefs[KEY_ANNOUNCE_SPEAK_REPEAT] = backup.announceSpeakRepeat
                prefs[KEY_ANNOUNCE_REPEAT_GAP] = backup.announceRepeatGap
                prefs[KEY_COLLECT_LOGS] = backup.collectLogs
                prefs[KEY_PERSIST_LOGS] = backup.persistLogs
            }
            // Return the DECRYPTED secrets so callers (e.g. reconnect-after-restore) get the real token,
            // not the "enc1:" ciphertext that was in the file.
            Result.success(backup.copy(token = haToken, notificationToken = notifToken, googleMapsApiKey = mapsKey))
        }
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

}
