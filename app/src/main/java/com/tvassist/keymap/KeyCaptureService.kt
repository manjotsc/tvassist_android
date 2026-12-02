package com.tvassist.keymap

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.tvassist.BuildConfig
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.tvassist.TvAssistApp
import com.tvassist.data.logs.DiagLog
import com.tvassist.data.settings.DEFAULT_VOLUME_HOLD_FIX_SECONDS
import com.tvassist.overlay.OverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * System-wide remote key capture. As an accessibility service it can observe button
 * presses while other apps are foregrounded, then classify them as single / double /
 * long press and act on the configured trigger key:
 *
 *  - single press → toggle the control overlay
 *  - double press → show the overlay
 *  - long press   → hide the overlay
 */
class KeyCaptureService : AccessibilityService() {

    private val app: TvAssistApp get() = application as TvAssistApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    /** KeyEvent keycode that triggers the overlay. 0 falls back to [DEFAULT_TRIGGER]. */
    @Volatile
    private var triggerKeyCode: Int = DEFAULT_TRIGGER

    /** KeyEvent keycode that opens Assist with the mic live. 0 = unset (no mic key). */
    @Volatile
    private var micKeyCode: Int = 0

    /** [com.tvassist.data.settings.Settings.volumeHoldFix]. */
    @Volatile
    private var volumeHoldFix = false

    @Volatile
    private var pauseMs = DEFAULT_VOLUME_HOLD_FIX_SECONDS * 1000L

    /** True while key filtering is switched off so a held volume button can repeat. */
    private var filteringPaused = false

    private var lastUpTime = 0L
    private var longPressFired = false

    private val longPressRunnable = Runnable {
        longPressFired = true
        OverlayService.hide(this)
    }
    private val singlePressRunnable = Runnable {
        OverlayService.toggle(this)
    }
    private val resumeFilteringRunnable = Runnable { setKeyFiltering(true) }

    /**
     * Issue #6: while this service filters key events, a held button does not repeat. The remote
     * sends one down and one up per hold (read off `getevent` on the VH21: a single DOWN held 4.2 s,
     * nothing between), so every repeat is synthesised by Android's input dispatcher — and those
     * never arrive while a filter is installed. On TVs that handle volume in the window manager the
     * volume keys do not reach [onKeyEvent] at all, so the volume change itself is the only signal.
     * By then the current hold's repeats are already lost; what pausing buys is that the *next* hold
     * repeats. That is the trade the setting describes.
     */
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!volumeHoldFix || intent == null) return
            val prev = intent.getIntExtra(EXTRA_PREV, -1)
            val value = intent.getIntExtra(EXTRA_VALUE, -1)
            DiagLog.i(TAG, "volume changed: stream=${intent.getIntExtra(EXTRA_STREAM, -1)} $prev→$value")
            // Releasing a volume button sends one more broadcast (seen on the VH21 as a re-armed pause
            // right after each key-up), and it moved nothing. Starting a pause on it put a Guide
            // press that came after the volume inside the window, so it opened the TV's guide.
            if (!volumeChangeStartsPause(prev, value)) return
            pauseKeyFiltering()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        scope.launch {
            app.settingsStore.settings
                .map { it.triggerKeyCode }
                .collect { code -> triggerKeyCode = if (code != 0) code else DEFAULT_TRIGGER }
        }
        scope.launch {
            app.settingsStore.settings
                .map { it.micKeyCode }
                .collect { code -> micKeyCode = code }
        }
        scope.launch {
            app.settingsStore.settings
                .map { it.volumeHoldFixSeconds }
                .collect { s -> pauseMs = volumePauseMs(s) }
        }
        scope.launch {
            app.settingsStore.settings
                .map { it.volumeHoldFix }
                .collect { on ->
                    volumeHoldFix = on
                    // Turned off mid-pause: give the trigger key back now, not when the pause ends.
                    if (!on) {
                        handler.removeCallbacks(resumeFilteringRunnable)
                        setKeyFiltering(true)
                    }
                }
        }
        // Exported because the sender is the system's AudioService and this is not a broadcast
        // the platform protects on every version. The worst a spoofed one can do is pause key
        // capture for a few seconds, and only with the setting on.
        ContextCompat.registerReceiver(
            this, volumeReceiver, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED,
        )
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        event ?: return false
        // Debug-gated: this fires for EVERY remote press system-wide, so it has no business in a
        // release build. It earns its place in debug because it is the only way to answer "did the
        // key reach us at all" — the question that comes up whenever a trigger appears dead, and
        // the one that cost an evening after this line was deleted outright rather than gated.
        if (BuildConfig.DEBUG) {
            android.util.Log.d(
                "KeyCaptureService",
                "onKeyEvent code=${event.keyCode} action=${event.action} " +
                    "trigger=$triggerKeyCode mic=$micKeyCode",
            )
        }
        // Where volume keys do reach us, react on the key-down rather than waiting for the volume to
        // change — and never consume them, so the TV still adjusts. A volume key bound as the
        // trigger or mic key is the user's choice and falls through to be handled as one.
        if (isVolumeKey(event.keyCode) && event.keyCode != triggerKeyCode && event.keyCode != micKeyCode) {
            if (volumeHoldFix && event.action == KeyEvent.ACTION_DOWN) pauseKeyFiltering()
            return false
        }

        // Interactive-notification control (keys mode): while an interactive notification is showing,
        // OK enlarges it (fullscreen camera) and BACK dismisses/collapses it. Other keys pass through.
        if (handleInteractiveKey(event)) return true

        // The voice bar's window is not focusable, so OK and BACK can only reach it through here —
        // the same arrangement as the interactive notification above. Checked first so a bar that
        // is already up answers to the remote's ordinary buttons.
        if (app.voice.isActive && handleVoiceKey(event)) return true

        // Mic key: one press opens Assist and starts listening; pressing it again finishes the
        // utterance, or asks a follow-up once an answer is up. Checked before the overlay trigger
        // so binding both to the same button still gets you the more specific action.
        if (micKeyCode != 0 && event.keyCode == micKeyCode) {
            if (event.action == KeyEvent.ACTION_UP) app.voice.trigger()
            return true
        }

        if (event.keyCode != triggerKeyCode) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    longPressFired = false
                    handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                }
            }

            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (longPressFired) {
                    longPressFired = false
                } else {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastUpTime < DOUBLE_TAP_MS) {
                        handler.removeCallbacks(singlePressRunnable)
                        lastUpTime = 0L
                        OverlayService.show(this) // double press
                    } else {
                        lastUpTime = now
                        handler.postDelayed(singlePressRunnable, DOUBLE_TAP_MS)
                    }
                }
            }
        }
        // Consume the trigger key so it doesn't leak to the foreground app.
        return true
    }

    /**
     * Route OK/BACK to an active interactive notification. Returns true (consuming the key) only when
     * an interactive notification is actually showing — otherwise keys pass through to the app.
     */
    /**
     * OK finishes the utterance — or dismisses a finished one, see [VoiceController.confirm], which
     * decides what it means in the phase the exchange is actually in. BACK abandons it; every other
     * key passes through to the app.
     */
    private fun handleVoiceKey(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.action == KeyEvent.ACTION_UP) app.voice.confirm()
                return true // consume down + up
            }
            KeyEvent.KEYCODE_BACK -> {
                if (event.action == KeyEvent.ACTION_UP) app.voice.cancel()
                return true
            }
        }
        return false
    }

    private fun handleInteractiveKey(event: KeyEvent): Boolean {
        val store = app.notificationStore
        val enlarged = store.enlargedId.value != null
        val active = store.activeInteractive()
        if (!enlarged && active == null) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (event.action == KeyEvent.ACTION_UP && !enlarged && active != null) store.enlarge(active.id)
                return true // consume down + up
            }
            KeyEvent.KEYCODE_BACK -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    if (enlarged) store.collapse() else active?.let { store.remove(it.id) }
                }
                return true
            }
            else -> return false
        }
    }

    /** Stop filtering keys for [pauseMs] after the last volume change. */
    private fun pauseKeyFiltering() {
        handler.removeCallbacks(resumeFilteringRunnable)
        setKeyFiltering(false)
        handler.postDelayed(resumeFilteringRunnable, pauseMs)
    }

    private fun setKeyFiltering(enabled: Boolean) {
        if (filteringPaused == !enabled) return
        val info = serviceInfo ?: return
        info.flags = if (enabled) {
            info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        } else {
            info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
        }
        serviceInfo = info
        filteringPaused = !enabled
        if (!enabled) {
            // A trigger press in flight would never see its UP, and its long press would fire.
            handler.removeCallbacks(longPressRunnable)
            longPressFired = false
        }
        // Detailed logging, not debug-only: whether the pause happened, and when, is the first thing
        // to ask of a report from a TV we cannot reach.
        DiagLog.i(TAG, "key filtering ${if (enabled) "resumed" else "paused"}")
    }

    private fun isVolumeKey(code: Int): Boolean =
        code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN ||
            code == KeyEvent.KEYCODE_VOLUME_MUTE

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* unused */ }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        isRunning = false
        runCatching { unregisterReceiver(volumeReceiver) }
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        return super.onUnbind(intent)
    }

    companion object {
        /** Default trigger when the user hasn't picked one: the MENU button. */
        const val DEFAULT_TRIGGER = KeyEvent.KEYCODE_MENU
        private const val LONG_PRESS_MS = 600L
        private const val DOUBLE_TAP_MS = 300L

        /** AudioService's hidden broadcast, sent on every stream volume change. */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        private const val EXTRA_PREV = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
        private const val TAG = "KeyCaptureService"

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}
