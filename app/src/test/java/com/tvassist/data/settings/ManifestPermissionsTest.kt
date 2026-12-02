package com.tvassist.data.settings

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The permissions the app declares. Each one is a line on a scanner's report and something the user
 * is asked to trust, so one that nothing uses is pure cost.
 */
class ManifestPermissionsTest {
    // Unit tests run with the module directory as the working directory.
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test fun `all files access is not declared`() {
        // Backups to Download/USB go through MediaStore on Android 10+, which needs no permission for
        // the app's own files; nothing has needed MANAGE_EXTERNAL_STORAGE since (removed 2026-12-02).
        assertFalse(manifest.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
    }

    @Test fun `MapLibre's location permissions are stripped from the merged manifest`() {
        // The library declares them; nothing here uses the TV's location. Deleting these two lines
        // would quietly put both permissions back into the APK.
        for (perm in listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")) {
            val decl = manifest.substringAfter("android.permission.$perm\"", "").substringBefore("/>")
            assertTrue("$perm must be declared with tools:node=\"remove\"", decl.contains("tools:node=\"remove\""))
        }
    }

    @Test fun `legacy storage access stops at Android 10`() {
        // Android 9 and below still write backups as plain files, and need these. Capped at API 29 so
        // newer TVs are never asked for them.
        for (perm in listOf("WRITE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE")) {
            val decl = manifest.substringAfter("android.permission.$perm\"").substringBefore("/>")
            assertTrue("$perm must keep android:maxSdkVersion=\"29\"", decl.contains("android:maxSdkVersion=\"29\""))
        }
    }
}
