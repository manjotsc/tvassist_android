package com.tvassist.ui.notify

import com.tvassist.data.notify.TvNotification

// Which notification plays video, kept free of Compose and Android so it can be unit-tested
// (NotificationVideoChoiceTest). The card, the enlarged view and NotificationVideoLayer all ask here.

/** True if [url] is a live stream (rtsp/hls/dash) rather than a still image. */
internal fun isStreamUrl(url: String): Boolean {
    val u = url.lowercase()
    // The path alone: a signed link (`manifest.mpd?token=…`) still ends in .mpd before its query,
    // and testing the whole URL showed it as a still unless the push also said media_type: video.
    val path = u.substringBefore('#').substringBefore('?')
    return u.startsWith("rtsp://") || u.startsWith("rtsps://") ||
        u.contains(".m3u8") || path.endsWith(".mpd")
}

/**
 * Whether [n] carries video — the same three cases [NotificationCard] resolves a stream from,
 * decidable before that resolution runs (a camera's stream URL comes back from HA asynchronously).
 */
internal fun hasVideo(n: TvNotification): Boolean =
    n.cameraStream.isNotBlank() ||
        (n.mediaType.equals("video", true) && n.mediaUrl.isNotBlank()) ||
        isStreamUrl(n.mediaUrl)

/**
 * At most one notification video plays: the enlarged one's if it has video, otherwise the newest.
 * Each player is a hardware decoder and, for a 4K camera, ~260 MB of buffers; two at once — a card
 * and its enlarged view — took the UR3 to 120 MB free with a dozen apps killed and a black enlarged
 * view. Cards that don't play keep their poster. An enlarged notification *without* video plays
 * nothing, so no other card's video runs underneath it.
 */
internal fun playingVideoId(items: List<TvNotification>, enlargedId: String?): String? =
    items.firstOrNull { it.id == enlargedId && hasVideo(it) }?.id
        ?: if (enlargedId != null) null else items.lastOrNull(::hasVideo)?.id
