package com.tvassist.data.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.tvassist.data.web.HttpRequest
import org.junit.Test

/** Pure-JVM tests for the wire-field → object mapping and speak-mode logic. */
class NotificationServerTest {

    private fun server(
        speakMode: String = "both",
        onSpeak: (List<String>, Map<String, String>) -> Unit = { _, _ -> },
    ) = NotificationServer(
        port = 0,
        store = NotificationStore(),
        defaultDuration = { 8 },
        speakMode = { speakMode },
        speak = onSpeak,
    )

    // ---- field parsing / aliases ----

    /** Issue #3: a pushed rtsp:// stream keeps TCP (go2rtc refuses UDP) unless the push asks for udp. */
    @Test fun `rtsp_transport defaults to tcp and only an explicit udp turns it off`() {
        val url = "rtsp://cam/x"
        assertEquals(true, server().fieldsToNotification(mapOf("message" to "x", "media_url" to url))!!.rtspTcp)
        assertEquals(true, server().fieldsToNotification(mapOf("message" to "x", "rtsp_transport" to "tcp"))!!.rtspTcp)
        assertEquals(false, server().fieldsToNotification(mapOf("message" to "x", "rtsp_transport" to "udp"))!!.rtspTcp)
        assertEquals(false, server().fieldsToNotification(mapOf("message" to "x", "rtspTransport" to "UDP"))!!.rtspTcp)
        // A typo is not a request for UDP.
        assertEquals(true, server().fieldsToNotification(mapOf("message" to "x", "rtsp_transport" to "udpp"))!!.rtspTcp)
    }

    @Test fun `border_color alias maps to borderColor`() {
        val n = server().fieldsToNotification(mapOf("message" to "hi", "border_color" to "#F00"))
        assertNotNull(n)
        assertEquals("#F00", n!!.borderColor)
    }

    @Test fun `legacy color still populates borderColor`() {
        val n = server().fieldsToNotification(mapOf("message" to "hi", "color" to "#0F0"))
        assertEquals("#0F0", n!!.borderColor)
    }

    @Test fun `camelCase aliases are accepted`() {
        val n = server().fieldsToNotification(
            mapOf("message" to "x", "cameraStream" to "camera.front", "iconUrl" to "http://i/x.png"),
        )!!
        assertEquals("camera.front", n.cameraStream)
        assertEquals("http://i/x.png", n.icon)
    }

    @Test fun `source2 accepts subsource and snake aliases`() {
        assertEquals("RestAPI", server().fieldsToNotification(mapOf("message" to "x", "subsource" to "RestAPI"))!!.source2)
        assertEquals("B", server().fieldsToNotification(mapOf("message" to "x", "source_2" to "B"))!!.source2)
    }

    @Test fun `media_type is parsed`() {
        val n = server().fieldsToNotification(mapOf("media_url" to "http://x/y", "media_type" to "video"))!!
        assertEquals("video", n.mediaType)
    }

    @Test fun `enlarge_timeout parses and defaults to -1`() {
        assertEquals(45, server().fieldsToNotification(mapOf("message" to "x", "enlarge_timeout" to "45"))!!.enlargeTimeout)
        assertEquals(-1, server().fieldsToNotification(mapOf("message" to "x"))!!.enlargeTimeout)
    }

    @Test fun `duration falls back to the default provider`() {
        assertEquals(8, server().fieldsToNotification(mapOf("message" to "x"))!!.durationSec)
        assertEquals(3, server().fieldsToNotification(mapOf("message" to "x", "duration" to "3"))!!.durationSec)
    }

    @Test fun `empty fields yield a null notification`() {
        assertNull(server().fieldsToNotification(emptyMap()))
    }

    // ---- id, and Home Assistant's nested `data:` block ----

    @Test fun `fields nested under HA's data block are flattened`() {
        // How HA's own notify platform shapes a call: message/title at the top, everything else
        // inside data. Nested keys used to be dropped whole, so the notification showed but with a
        // generated id and the default duration.
        val f = server().jsonToFields(
            """{"message":"Someone at the door","data":{"id":"doorbell","duration":20}}""",
        )
        assertEquals("Someone at the door", f["message"])
        assertEquals("doorbell", f["id"])
        assertEquals("20", f["duration"])
    }

    @Test fun `a top-level field wins over a nested one of the same name`() {
        val f = server().jsonToFields("""{"id":"outer","data":{"id":"inner"}}""")
        assertEquals("outer", f["id"])
    }

    @Test fun `a supplied id is used verbatim and a generated one is marked`() {
        assertEquals("doorbell", server().fieldsToNotification(mapOf("message" to "x", "id" to "doorbell"))!!.id)
        assertTrue(server().fieldsToNotification(mapOf("message" to "x"))!!.id.startsWith("auto-"))
    }

    @Test fun `a bare icon is enough content`() {
        assertNotNull(server().fieldsToNotification(mapOf("icon" to "mdi:bell")))
    }

    @Test fun `pill parses border_color and entity aliases`() {
        val p = server().fieldsToFixed("p1", mapOf("message" to "x", "border_color" to "#00F", "entity_id" to "sensor.a"))
        assertEquals("#00F", p.borderColor)
        assertEquals("sensor.a", p.entity)
        assertEquals("p1", p.id)
    }

    // ---- speak_mode → utterance sequence ----

    private fun spoken(mode: String, perCall: Map<String, String> = emptyMap()): List<String> {
        var captured: List<String> = emptyList()
        val s = server(speakMode = mode, onSpeak = { utterances, _ -> captured = utterances })
        s.speakNotification(TvNotification(id = "1", message = "Msg", title = "Ttl"), perCall)
        return captured
    }

    @Test fun `both mode joins title and message`() = assertEquals(listOf("Ttl. Msg"), spoken("both"))
    @Test fun `separate mode yields two utterances`() = assertEquals(listOf("Ttl", "Msg"), spoken("separate"))
    @Test fun `message mode speaks only the message`() = assertEquals(listOf("Msg"), spoken("message"))
    @Test fun `title mode speaks only the title`() = assertEquals(listOf("Ttl"), spoken("title"))

    @Test fun `per-call speak_mode overrides the default`() =
        assertEquals(listOf("Ttl"), spoken("both", mapOf("speak_mode" to "title")))

    @Test fun `separate mode drops a blank segment`() {
        var captured: List<String> = emptyList()
        val s = server(speakMode = "separate", onSpeak = { u, _ -> captured = u })
        s.speakNotification(TvNotification(id = "1", message = "Msg", title = ""), emptyMap())
        assertEquals(listOf("Msg"), captured)
    }

    // ---- /sidebar (issue #8) ----

    private fun sidebarCall(query: Map<String, String>, token: String = "", header: String? = null): Pair<Int, List<String>> {
        val calls = mutableListOf<String>()
        val srv = NotificationServer(port = 0, store = NotificationStore(), token = { token }, sidebar = { calls += it })
        val headers = if (header != null) mapOf("x-token" to header) else emptyMap()
        val res = srv.handle(HttpRequest("POST", "/sidebar", query, headers, ""))
        return res.status to calls
    }

    @Test fun `sidebar defaults to toggle and accepts open, close and their synonyms`() {
        assertEquals(200 to listOf("toggle"), sidebarCall(emptyMap()))
        assertEquals(200 to listOf("toggle"), sidebarCall(mapOf("action" to "toggle")))
        assertEquals(200 to listOf("open"), sidebarCall(mapOf("action" to "open")))
        assertEquals(200 to listOf("open"), sidebarCall(mapOf("action" to " Show ")))
        assertEquals(200 to listOf("close"), sidebarCall(mapOf("action" to "close")))
        assertEquals(200 to listOf("close"), sidebarCall(mapOf("action" to "HIDE")))
    }

    @Test fun `an unknown sidebar action is refused and does nothing`() {
        assertEquals(400 to emptyList<String>(), sidebarCall(mapOf("action" to "opne")))
    }

    @Test fun `a sidebar the TV refuses to start answers 500 instead of dropping the connection`() {
        // Android 12+ may refuse a background foreground-service start; HA must hear about it.
        val srv = NotificationServer(
            port = 0, store = NotificationStore(),
            sidebar = { throw IllegalStateException("startForegroundService not allowed") },
        )
        val res = srv.handle(HttpRequest("POST", "/sidebar", mapOf("action" to "open"), emptyMap(), ""))
        assertEquals(500, res.status)
    }

    @Test fun `sidebar needs the token like every other endpoint`() {
        assertEquals(401 to emptyList<String>(), sidebarCall(mapOf("action" to "open"), token = "secret"))
        assertEquals(200 to listOf("open"), sidebarCall(mapOf("action" to "open"), token = "secret", header = "secret"))
    }
}
