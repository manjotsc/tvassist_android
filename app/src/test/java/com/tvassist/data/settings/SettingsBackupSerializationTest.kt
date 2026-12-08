package com.tvassist.data.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guards backup/restore: every field must survive a JSON round-trip, and an older backup that
 *  predates newer fields must decode to their defaults (backward compatibility). */
class SettingsBackupSerializationTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun `backup round-trips with non-default values`() {
        val original = SettingsBackup(
            announceSpeakMode = "separate",
            announceSoundRepeat = "loop",
            announceSpeakRepeat = "loop",
            announceRepeatGap = 5,
            interactiveEnlargeTimeout = 120,
            notificationDefaultDuration = 12,
            mapProvider = "google",
            mapOsmDark = false,
            mapStyle = "dark",
            collectLogs = false,
            persistLogs = true,
            volumeHoldFix = true,
            volumeHoldFixSeconds = 15,
            launcherChannel = true,
        )
        val encoded = json.encodeToString(SettingsBackup.serializer(), original)
        val decoded = json.decodeFromString(SettingsBackup.serializer(), encoded)
        assertEquals(original, decoded)
    }

    @Test fun `an older backup missing new fields decodes to defaults`() {
        val decoded = json.decodeFromString(SettingsBackup.serializer(), "{}")
        assertEquals(2, decoded.announceRepeatGap)
        assertEquals("once", decoded.announceSoundRepeat)
        assertEquals("both", decoded.announceSpeakMode)
        assertEquals(0, decoded.interactiveEnlargeTimeout)
        // Maps: no choice yet (keep the old Google-if-keyed rule), OpenStreetMap dark, Google roadmap.
        assertEquals("", decoded.mapProvider)
        assertEquals(true, decoded.mapOsmDark)
        assertEquals("roadmap", decoded.mapStyle)
        // Logs: collected by default, in memory only.
        assertEquals(true, decoded.collectLogs)
        assertEquals(false, decoded.persistLogs)
        // Volume hold fix (#6): off, with the 10 s pause it uses once turned on.
        assertEquals(false, decoded.volumeHoldFix)
        assertEquals(DEFAULT_VOLUME_HOLD_FIX_SECONDS, decoded.volumeHoldFixSeconds)
        // Launcher channel (#9): off, so restoring an old backup never adds a home-screen row.
        assertEquals(false, decoded.launcherChannel)
    }
}
