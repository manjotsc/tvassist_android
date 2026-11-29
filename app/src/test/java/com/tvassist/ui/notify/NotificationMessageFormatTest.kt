package com.tvassist.ui.notify

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationMessageFormatTest {

    @Test fun `line breaks are kept`() {
        assertEquals("Line 1\nLine 2", formatNotificationMessage("Line 1\nLine 2"))
    }

    @Test fun `spaces around a line break are dropped`() {
        assertEquals("Line 1\nLine 2", formatNotificationMessage("Line 1 \n Line 2"))
    }

    @Test fun `runs of spaces collapse to one`() {
        assertEquals("a b", formatNotificationMessage("  a   b "))
    }
}
