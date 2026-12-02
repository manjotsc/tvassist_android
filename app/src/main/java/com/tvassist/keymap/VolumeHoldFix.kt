package com.tvassist.keymap

// The volume hold fix's two decisions (issue #6), kept free of Android so VolumeHoldFixTest can pin
// them. KeyCaptureService does the pausing.

/**
 * Whether an `android.media.VOLUME_CHANGED_ACTION` from [prev] to [value] should start the pause.
 * Releasing a volume button sends one more broadcast that moved nothing (seen on the VH21 as a
 * re-armed pause right after each key-up); starting a pause on it put a Guide press that came after
 * the volume inside the window, so it opened the TV's guide. A broadcast without the previous value
 * (-1) counts as a change.
 */
internal fun volumeChangeStartsPause(prev: Int, value: Int): Boolean = !(prev >= 0 && prev == value)

/** The pause in milliseconds for the setting's [seconds], held to 1–60 s whatever was stored. */
internal fun volumePauseMs(seconds: Int): Long = seconds.coerceIn(1, 60) * 1000L
