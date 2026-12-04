package com.rgfs.chatui.tools

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NowTest {
    @Test fun saysTheDayDateTimeAndZone() {
        val now = ZonedDateTime.of(2026, 12, 4, 9, 5, 0, 0, ZoneId.of("Europe/London"))
        assertEquals("Current date and time: Friday 4 December 2026, 09:05 (Europe/London).", Now.line(now))
    }
}
