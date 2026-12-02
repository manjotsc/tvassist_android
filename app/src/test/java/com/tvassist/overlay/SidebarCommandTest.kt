package com.tvassist.overlay

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SidebarActivity (issue #8): launchers and key mappers reach the sidebar only through the intent
 * actions in the manifest, and a typo there fails silently — the launch resolves to nothing.
 */
class SidebarCommandTest {
    @Test fun `each action maps to its command and anything else toggles`() {
        assertEquals("open", sidebarCommandFor(SidebarActivity.ACTION_OPEN))
        assertEquals("close", sidebarCommandFor(SidebarActivity.ACTION_CLOSE))
        assertEquals("toggle", sidebarCommandFor(SidebarActivity.ACTION_TOGGLE))
        // Launched by component with no action (a launcher shortcut), or by MAIN.
        assertEquals("toggle", sidebarCommandFor(null))
        assertEquals("toggle", sidebarCommandFor("android.intent.action.MAIN"))
    }

    @Test fun `the manifest declares every action the activity handles`() {
        // Unit tests run with the module directory as the working directory.
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val activity = manifest.substringAfter("android:name=\".overlay.SidebarActivity\"").substringBefore("</activity>")
        for (action in listOf(SidebarActivity.ACTION_TOGGLE, SidebarActivity.ACTION_OPEN, SidebarActivity.ACTION_CLOSE)) {
            assertTrue("$action missing from SidebarActivity's intent filter", activity.contains("\"$action\""))
        }
        assertTrue("SidebarActivity must be exported for other apps to launch it", activity.contains("android:exported=\"true\""))
        // Without DEFAULT, an implicit startActivity(Intent(action)) does not resolve to it.
        assertTrue(activity.contains("android.intent.category.DEFAULT"))
    }
}
