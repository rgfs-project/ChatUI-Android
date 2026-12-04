package com.rgfs.chatui.tools

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One line telling the model when "now" is, sent with every message: a model has no clock, and
 * not every model (or every chat) has the get_time tool. It goes with the message rather than the
 * system instruction, so a cached conversation stays valid as the minutes pass.
 */
object Now {
    private val format = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH)

    fun line(now: ZonedDateTime = ZonedDateTime.now()): String =
        "Current date and time: ${now.format(format)} (${now.zone.id})."
}
