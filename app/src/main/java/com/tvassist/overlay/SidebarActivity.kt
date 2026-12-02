package com.tvassist.overlay

import android.app.Activity
import android.os.Bundle

/**
 * Opens, closes or toggles the sidebar for whatever launches it, then goes away without ever
 * drawing — issue #8. A remote with no spare key (an HDMI-CEC remote passes only D-pad, OK, Back
 * and Home) cannot reach the trigger key, but launchers and key mappers (Projectivy, tvQuickActions)
 * can launch an activity or send an intent, and that is what this is for. Home Assistant has
 * `POST /sidebar` on the notification server instead.
 *
 * By intent action:
 *  - `com.tvassist.action.TOGGLE_SIDEBAR`, or launched by component with no action: toggle
 *  - `com.tvassist.action.OPEN_SIDEBAR`
 *  - `com.tvassist.action.CLOSE_SIDEBAR`
 *
 * Exported with no permission, so any installed app can open the sidebar. That is the point of it,
 * and opening the sidebar operates nothing: every control in it still needs a press on the remote.
 *
 * `Theme.NoDisplay` and finishing in onCreate mean there is never a window: the sidebar closes
 * itself when it loses focus, and an activity window of ours appearing and leaving would take
 * focus from it.
 */
class SidebarActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = sidebarCommandFor(intent?.action)
        OverlayService.command(this, action)
        finish()
    }

    companion object {
        const val ACTION_TOGGLE = "com.tvassist.action.TOGGLE_SIDEBAR"
        const val ACTION_OPEN = "com.tvassist.action.OPEN_SIDEBAR"
        const val ACTION_CLOSE = "com.tvassist.action.CLOSE_SIDEBAR"
    }
}

/** The [OverlayService.command] word for a launch [action]: anything that is not open or close toggles. */
internal fun sidebarCommandFor(action: String?): String = when (action) {
    SidebarActivity.ACTION_OPEN -> "open"
    SidebarActivity.ACTION_CLOSE -> "close"
    else -> "toggle"
}
