package com.greybox.projectmesh.messaging.data.dao

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.greybox.projectmesh.db.MeshDatabase
import com.greybox.projectmesh.messaging.data.entities.Message
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * The three chat read queries order by arrival time, then by insert order.
 *
 * Without `id ASC`, SQLite happens to return ties in rowid order, so a plain tie test
 * would pass with or without the tie-breaker. `reverse_unordered_selects` makes SQLite
 * scan the table backwards, so any order the query does not state comes out reversed
 * and the tie tests fail if `, id ASC` is removed.
 */
class MessageDaoOrderingTest {
    private lateinit var db: MeshDatabase
    private lateinit var dao: MessageDao

    @Before
    fun setUp() {
        db =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext<Context>(),
                    MeshDatabase::class.java,
                ).build()
        db.openHelper.writableDatabase.execSQL("PRAGMA reverse_unordered_selects = ON")
        dao = db.messageDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun insert(vararg rows: Pair<Long, String>) =
        runBlocking {
            rows.forEach { (time, content) ->
                dao.addMessage(Message(0, time, content, "Me", CHAT))
            }
        }

    private fun chatFlow() = runBlocking { dao.getChatMessagesFlow(CHAT).first() }

    private fun multipleNames() =
        runBlocking {
            dao.getChatMessagesFlowMultipleNames(listOf(CHAT, "other-chat")).first()
        }

    private fun sync() = dao.getChatMessagesSync(CHAT)

    private fun insertOutOfOrder() = insert(300L to "c", 100L to "a", 200L to "b")

    private fun insertTies() = insert(500L to "first", 500L to "second", 500L to "third")

    @Test
    fun chatFlow_sortsByArrivalTime() {
        insertOutOfOrder()
        assertEquals(listOf("a", "b", "c"), chatFlow().map { it.content })
    }

    @Test
    fun chatFlow_breaksTiesByInsertOrder() {
        insertTies()
        assertEquals(listOf("first", "second", "third"), chatFlow().map { it.content })
    }

    @Test
    fun multipleNames_sortsByArrivalTime() {
        insertOutOfOrder()
        assertEquals(listOf("a", "b", "c"), multipleNames().map { it.content })
    }

    @Test
    fun multipleNames_breaksTiesByInsertOrder() {
        insertTies()
        assertEquals(listOf("first", "second", "third"), multipleNames().map { it.content })
    }

    @Test
    fun sync_sortsByArrivalTime() {
        insertOutOfOrder()
        assertEquals(listOf("a", "b", "c"), sync().map { it.content })
    }

    @Test
    fun sync_breaksTiesByInsertOrder() {
        insertTies()
        assertEquals(listOf("first", "second", "third"), sync().map { it.content })
    }

    private companion object {
        const val CHAT = "test-chat"
    }
}
