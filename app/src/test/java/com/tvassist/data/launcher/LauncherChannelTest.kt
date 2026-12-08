package com.tvassist.data.launcher

import com.tvassist.overlay.SidebarActivity
import com.tvassist.overlay.sidebarCommandFor
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The launcher channel (issue #9). Most of it talks to the TV provider and is checked on a device,
 * but every way it broke while being built was a silent one — a log line, a card that did nothing,
 * art a launcher drew wrongly — so the parts that can be checked without a device are pinned here.
 */
class LauncherChannelTest {

    // ---- What the card does ----

    @Test fun `the card opens the sidebar rather than toggling it`() {
        assertEquals(SidebarActivity.ACTION_OPEN, LauncherChannel.CARD_ACTION)
        assertEquals("open", sidebarCommandFor(LauncherChannel.CARD_ACTION))
    }

    @Test fun `the internal id stored on users' TVs does not change`() {
        // sync() finds its channel and card again by this marker; renaming it would leave every
        // existing channel orphaned and add a second row beside it.
        assertEquals("tvassist-sidebar", LauncherChannel.INTERNAL_ID)
    }

    // ---- One channel, one card ----

    @Test fun `keepFirst keeps one channel and deletes the rest`() {
        assertEquals(null to emptyList<Long>(), LauncherChannel.keepFirst(emptyList()))
        assertEquals(7L to emptyList<Long>(), LauncherChannel.keepFirst(listOf(7L)))
        assertEquals(7L to listOf(9L, 12L), LauncherChannel.keepFirst(listOf(7L, 9L, 12L)))
    }

    @Test fun `planCards keeps the first marked card and deletes everything else`() {
        val id = LauncherChannel.INTERNAL_ID
        assertEquals(null to emptyList<Long>(), LauncherChannel.planCards(emptyList()))
        assertEquals(3L to emptyList<Long>(), LauncherChannel.planCards(listOf(3L to id)))
        // A duplicate from an interrupted run, and an unmarked row, both go.
        assertEquals(
            4L to listOf(2L, 5L),
            LauncherChannel.planCards(listOf(2L to null, 4L to id, 5L to id)),
        )
    }

    @Test fun `with no marked card every row is deleted and a fresh one is inserted`() {
        val (keep, delete) = LauncherChannel.planCards(listOf(1L to null, 2L to "something-else"))
        assertNull(keep)
        assertEquals(listOf(1L, 2L), delete)
    }

    // ---- Manifest ----

    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test fun `the manifest declares WRITE_EPG_DATA`() {
        // Without it the provider refuses even the app's own preview channel. The failure is a
        // SecurityException caught and logged in sync(), so the only symptom is a missing row.
        assertTrue(manifest.contains("com.android.providers.tv.permission.WRITE_EPG_DATA"))
    }

    @Test fun `the manifest lets the app see the TV provider`() {
        // Android 11+ hides other apps' providers unless queried; isSupported() would then say a
        // TV with channels has none.
        val queries = manifest.substringAfter("<queries>", "").substringBefore("</queries>")
        assertTrue(queries.contains("android:authorities=\"android.media.tv\""))
    }

    // ---- Card art ----

    private val card: Png by lazy { Png.read(File("src/main/res/drawable-nodpi/channel_card_toggle.png")) }

    private fun alpha(x: Int, y: Int) = card.argb(x, y) ushr 24

    @Test fun `card art is 16 by 9 and large enough for a 4K screen`() {
        // The card declares ASPECT_RATIO_16_9; art of another shape is cropped or letterboxed.
        assertEquals(card.width * 9, card.height * 16)
        assertTrue("card art is ${card.width} px wide", card.width >= 640)
    }

    @Test fun `card art is transparent around the toggle`() {
        // Projectivy fills behind transparent art with the user's chosen card colour, the same as
        // for the Projectivy Icon Pack; an opaque background would hide that and look out of place.
        assertEquals("card art must be RGBA (PNG colour type 6)", 6, card.colourType)
        val w = card.width - 1
        val h = card.height - 1
        for ((x, y) in listOf(0 to 0, w to 0, 0 to h, w to h, w / 2 to 0, w / 2 to h, 0 to h / 2, w to h / 2)) {
            assertEquals("pixel ($x, $y) should be transparent", 0, alpha(x, y))
        }
    }

    @Test fun `card art toggle is solid, knob included`() {
        // Only the background may be see-through. The knob was once a hole, and the launcher's card
        // colour showed through the middle of the logo.
        val cy = card.height / 2
        val pill = card.width * 33 / 100   // left half of the pill
        val knob = card.width * 61 / 100   // centre of the knob
        assertEquals(255, alpha(pill, cy))
        assertEquals(255, alpha(knob, cy))
        val knobRgb = card.argb(knob, cy) and 0xFFFFFF
        assertEquals("the knob is white", 0xFFFFFF, knobRgb)
    }

    // ---- Row logo ----

    @Test fun `the row logo is drawn on a transparent canvas with a solid white knob`() {
        val xml = File("src/main/res/drawable/ic_brand_logo_transparent.xml").readText()
        // No full-bleed tile path, unlike ic_brand_logo.
        assertTrue(!xml.contains("M0,0 H100 V100 H0 Z"))
        // No evenOdd hole: the knob is painted, not cut out.
        assertTrue(!xml.contains("evenOdd"))
        assertTrue(xml.contains("android:fillColor=\"#FFFFFFFF\""))
    }
}

/**
 * Just enough PNG to check the card art: 8-bit, non-interlaced, RGBA or RGB. The JVM unit tests
 * compile against android.jar, which has neither java.awt nor javax.imageio; java.util.zip does.
 */
private class Png(val width: Int, val height: Int, val colourType: Int, private val px: ByteArray) {
    private val bpp = if (colourType == 6) 4 else 3

    fun argb(x: Int, y: Int): Int {
        val i = (y * width + x) * bpp
        val r = px[i].toInt() and 255
        val g = px[i + 1].toInt() and 255
        val b = px[i + 2].toInt() and 255
        val a = if (bpp == 4) px[i + 3].toInt() and 255 else 255
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    companion object {
        fun read(file: File): Png {
            val input = DataInputStream(file.inputStream().buffered())
            input.skipBytes(8) // signature
            var width = 0
            var height = 0
            var colourType = 0
            val idat = ByteArrayOutputStream()
            while (true) {
                val length = input.readInt()
                val type = String(ByteArray(4).also { input.readFully(it) }, Charsets.US_ASCII)
                val data = ByteArray(length).also { input.readFully(it) }
                input.readInt() // CRC
                when (type) {
                    "IHDR" -> {
                        val d = DataInputStream(data.inputStream())
                        width = d.readInt()
                        height = d.readInt()
                        check(d.readUnsignedByte() == 8) { "only 8-bit PNGs are supported" }
                        colourType = d.readUnsignedByte()
                        d.readUnsignedByte() // compression
                        d.readUnsignedByte() // filter
                        check(d.readUnsignedByte() == 0) { "interlaced PNGs are not supported" }
                    }
                    "IDAT" -> idat.write(data)
                    "IEND" -> break
                }
            }
            check(colourType == 6 || colourType == 2) { "unsupported PNG colour type $colourType" }
            val bpp = if (colourType == 6) 4 else 3
            val stride = width * bpp
            val raw = ByteArray((stride + 1) * height)
            Inflater().run {
                setInput(idat.toByteArray())
                var off = 0
                while (off < raw.size && !finished()) off += inflate(raw, off, raw.size - off)
                end()
            }
            val out = ByteArray(stride * height)
            for (y in 0 until height) {
                val filter = raw[y * (stride + 1)].toInt()
                for (x in 0 until stride) {
                    val cur = raw[y * (stride + 1) + 1 + x].toInt() and 255
                    val a = if (x >= bpp) out[y * stride + x - bpp].toInt() and 255 else 0
                    val b = if (y > 0) out[(y - 1) * stride + x].toInt() and 255 else 0
                    val c = if (x >= bpp && y > 0) out[(y - 1) * stride + x - bpp].toInt() and 255 else 0
                    val v = when (filter) {
                        0 -> cur
                        1 -> cur + a
                        2 -> cur + b
                        3 -> cur + (a + b) / 2
                        4 -> {
                            val p = a + b - c
                            val pa = kotlin.math.abs(p - a)
                            val pb = kotlin.math.abs(p - b)
                            val pc = kotlin.math.abs(p - c)
                            cur + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
                        }
                        else -> error("bad PNG filter $filter")
                    }
                    out[y * stride + x] = v.toByte()
                }
            }
            return Png(width, height, colourType, out)
        }
    }
}
