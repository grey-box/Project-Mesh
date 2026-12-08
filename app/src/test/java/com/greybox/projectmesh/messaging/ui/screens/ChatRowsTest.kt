package com.greybox.projectmesh.messaging.ui.screens

import com.greybox.projectmesh.messaging.data.entities.Message
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ChatRowsTest {
    private val utc = ZoneOffset.UTC
    private val day1 = LocalDate.of(2026, 12, 7)
    private val day2 = LocalDate.of(2026, 12, 8)

    private fun at(
        day: LocalDate,
        hour: Int,
        minute: Int,
    ) = day.atTime(hour, minute).toInstant(utc).toEpochMilli()

    private fun msg(
        id: Int,
        sender: String,
        time: Long,
    ) = Message(id = id, dateReceived = time, content = "m$id", sender = sender, chat = "c")

    // Compact form: "D:<date>" for a day header, "<id><start><end>" for a bubble,
    // where start/end are "[" and "]" when the bubble starts or ends its run.
    private fun shape(rows: List<ChatRow>) =
        rows.map { row ->
            when (row) {
                is ChatRow.Day -> "D:${row.date}"
                is ChatRow.Bubble ->
                    (if (row.startsGroup) "[" else "") + row.message.id + (if (row.endsGroup) "]" else "")
            }
        }

    @Test
    fun `no messages give no rows`() {
        assertEquals(emptyList<ChatRow>(), chatRows(emptyList(), utc))
    }

    @Test
    fun `a day header comes before the first message of each day`() {
        val rows =
            chatRows(
                listOf(msg(1, "Me", at(day1, 9, 0)), msg(2, "Me", at(day2, 9, 0))),
                utc,
            )
        assertEquals(listOf("D:$day1", "[1]", "D:$day2", "[2]"), shape(rows))
    }

    @Test
    fun `messages from one sender a few minutes apart form one run`() {
        val rows =
            chatRows(
                listOf(
                    msg(1, "Me", at(day1, 9, 0)),
                    msg(2, "Me", at(day1, 9, 3)),
                    msg(3, "Me", at(day1, 9, 5)),
                ),
                utc,
            )
        assertEquals(listOf("D:$day1", "[1", "2", "3]"), shape(rows))
    }

    @Test
    fun `a different sender starts a new run`() {
        val rows =
            chatRows(
                listOf(msg(1, "Me", at(day1, 9, 0)), msg(2, "Ana", at(day1, 9, 1))),
                utc,
            )
        assertEquals(listOf("D:$day1", "[1]", "[2]"), shape(rows))
    }

    @Test
    fun `a gap of more than five minutes starts a new run`() {
        val rows =
            chatRows(
                listOf(msg(1, "Me", at(day1, 9, 0)), msg(2, "Me", at(day1, 9, 6))),
                utc,
            )
        assertEquals(listOf("D:$day1", "[1]", "[2]"), shape(rows))
    }

    @Test
    fun `midnight breaks a run even when the messages are close`() {
        val rows =
            chatRows(
                listOf(msg(1, "Me", at(day1, 23, 59)), msg(2, "Me", at(day2, 0, 1))),
                utc,
            )
        assertEquals(listOf("D:$day1", "[1]", "D:$day2", "[2]"), shape(rows))
    }
}
