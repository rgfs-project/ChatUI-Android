package com.rgfs.chatui.ui.chatlist

import com.rgfs.chatui.data.ChatListItem
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeGroupsTest {
    private val zone = ZoneOffset.UTC
    private val now = LocalDateTime.of(2026, 12, 3, 9, 0).toInstant(zone)

    private fun chat(id: Long, at: LocalDateTime) = ChatListItem(id, "c$id", null, false, at.toInstant(zone).toEpochMilli())

    @Test
    fun groupsByCalendarDay_keepingOrder() {
        val chats = listOf(
            chat(1, LocalDateTime.of(2026, 12, 3, 0, 5)),
            chat(2, LocalDateTime.of(2026, 12, 2, 23, 59)),
            chat(3, LocalDateTime.of(2026, 11, 28, 12, 0)),
            chat(4, LocalDateTime.of(2026, 11, 10, 12, 0)),
            chat(5, LocalDateTime.of(2026, 10, 1, 12, 0)),
            chat(6, LocalDateTime.of(2026, 9, 30, 12, 0)),
        )
        assertEquals(
            listOf(
                TimeGroup.Today to listOf(1L),
                TimeGroup.Yesterday to listOf(2L),
                TimeGroup.Previous7Days to listOf(3L),
                TimeGroup.Previous30Days to listOf(4L),
                TimeGroup.Month(YearMonth.of(2026, 10)) to listOf(5L),
                TimeGroup.Month(YearMonth.of(2026, 9)) to listOf(6L),
            ),
            groupByTime(chats, now, zone).map { (g, list) -> g to list.map { it.id } },
        )
    }
}
