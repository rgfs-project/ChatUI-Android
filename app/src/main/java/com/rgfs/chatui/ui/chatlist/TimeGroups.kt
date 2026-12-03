package com.rgfs.chatui.ui.chatlist

import com.rgfs.chatui.data.ChatListItem
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** When a chat was last used, as shown in the chat list's section headers. */
sealed interface TimeGroup {
    data object Today : TimeGroup
    data object Yesterday : TimeGroup
    data object Previous7Days : TimeGroup
    data object Previous30Days : TimeGroup
    data class Month(val month: YearMonth) : TimeGroup
}

/** Groups chats (newest first) by how long ago they were last used, keeping their order. */
fun groupByTime(
    chats: List<ChatListItem>,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<TimeGroup, List<ChatListItem>>> {
    val today = LocalDate.ofInstant(now, zone)
    return chats
        .groupBy { chat ->
            val day = LocalDate.ofInstant(Instant.ofEpochMilli(chat.updatedAt), zone)
            val days = ChronoUnit.DAYS.between(day, today)
            when {
                days <= 0 -> TimeGroup.Today
                days == 1L -> TimeGroup.Yesterday
                days <= 7 -> TimeGroup.Previous7Days
                days <= 30 -> TimeGroup.Previous30Days
                else -> TimeGroup.Month(YearMonth.from(day))
            }
        }
        .toList()
}
