package com.tvassist.ui.notify

import com.tvassist.data.notify.TvNotification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which notification's video plays. NotificationVideoLayer composes exactly one player from this, and
 * OK/BACK keep that same player only because the answer does not change between the card and the
 * enlarged view (issue #4) — a different id would release the stream and open another.
 */
class NotificationVideoChoiceTest {
    private fun video(id: String) = TvNotification(id = id, message = "", mediaUrl = "rtsp://cam/$id")
    private fun still(id: String) = TvNotification(id = id, message = "", mediaUrl = "https://x/$id.jpg")

    @Test fun `the newest video plays when nothing is enlarged`() {
        val items = listOf(video("a"), still("b"), video("c"), still("d"))
        assertEquals("c", playingVideoId(items, enlargedId = null))
    }

    @Test fun `enlarging a video notification keeps the same one playing`() {
        // The invariant behind a seamless OK: enlarging the newest video must not change the answer.
        val items = listOf(video("a"), video("b"))
        assertEquals(playingVideoId(items, null), playingVideoId(items, "b"))
    }

    @Test fun `an enlarged older video plays instead of the newest`() {
        val items = listOf(video("a"), video("b"))
        assertEquals("a", playingVideoId(items, enlargedId = "a"))
    }

    @Test fun `an enlarged notification without video plays nothing`() {
        // Otherwise a second decoder would run under a full-screen still.
        val items = listOf(video("a"), still("b"))
        assertNull(playingVideoId(items, enlargedId = "b"))
    }

    @Test fun `no video, nothing plays`() {
        assertNull(playingVideoId(listOf(still("a")), null))
        assertNull(playingVideoId(emptyList(), null))
    }

    @Test fun `what counts as video`() {
        assertTrue(hasVideo(TvNotification(id = "1", message = "", cameraStream = "camera.door")))
        assertTrue(hasVideo(TvNotification(id = "2", message = "", mediaUrl = "https://x/clip.mp4", mediaType = "video")))
        assertTrue(hasVideo(TvNotification(id = "3", message = "", mediaUrl = "https://x/live/index.M3U8")))
        assertTrue(hasVideo(TvNotification(id = "4", message = "", mediaUrl = "RTSPS://cam/stream")))
        assertTrue(hasVideo(TvNotification(id = "5", message = "", mediaUrl = "https://x/manifest.mpd")))
        // A signed DASH link: the query string follows the .mpd.
        assertTrue(hasVideo(TvNotification(id = "5b", message = "", mediaUrl = "https://x/manifest.mpd?token=abc&exp=1")))
        assertTrue(hasVideo(TvNotification(id = "5c", message = "", mediaUrl = "https://x/live/Manifest.MPD#t=10")))
        // Only the path counts: ".mpd" in a query value is not a stream.
        assertFalse(hasVideo(TvNotification(id = "5d", message = "", mediaUrl = "https://x/snap.jpg?from=a.mpd")))
        assertFalse(hasVideo(TvNotification(id = "6", message = "", mediaUrl = "https://x/snap.jpg")))
        // A clip only counts when the push says it is video; the URL alone is not a stream.
        assertFalse(hasVideo(TvNotification(id = "7", message = "", mediaUrl = "https://x/clip.mp4")))
        assertFalse(hasVideo(TvNotification(id = "8", message = "", mediaType = "video")))
    }
}
