package com.rgfs.chatui.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ChatRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = ChatRepository(db.chatDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun createChat_titlesFromFirstMessage_andSavesMessages() = runTest {
        val id = repo.createChat("How much does a Canon ED lens cost?")
        repo.addMessage(id, "user", "How much does a Canon ED lens cost?")
        repo.addMessage(id, "assistant", "It depends on the lens.", model = "Gemma 4 E2B")

        val chats = repo.chats.first()
        assertEquals(1, chats.size)
        assertEquals("How much does a Canon ED lens cost?", chats[0].title)
        val messages = repo.messages(id).first()
        assertEquals(listOf("user", "assistant"), messages.map { it.role })
        assertEquals("Gemma 4 E2B", messages[1].model)
    }

    @Test
    fun search_findsTitlesAndMessageText_withPrefixes() = runTest {
        val a = repo.createChat("Sourdough starter")
        repo.addMessage(a, "user", "My starter smells like acetone, is that normal?")
        val b = repo.createChat("Roman aqueducts")
        repo.addMessage(b, "assistant", "The Aqua Appia was the first Roman aqueduct.")

        assertEquals(listOf(a), repo.search("sourdough").map { it.chatId })
        // Prefix match inside message text, with a snippet.
        val hits = repo.search("aceton")
        assertEquals(listOf(a), hits.map { it.chatId })
        assertTrue(hits[0].snippet!!.contains("acetone"))
        // Several words must all match.
        assertEquals(listOf(b), repo.search("first aqueduct").map { it.chatId })
        // Punctuation that would break FTS syntax is ignored.
        assertEquals(listOf(b), repo.search("\"Appia*(").map { it.chatId })
        assertTrue(repo.search("   ").isEmpty())
    }

    @Test
    fun search_dropsDeletedChats() = runTest {
        val id = repo.createChat("Temporary thoughts")
        repo.addMessage(id, "user", "zebra crossing")
        repo.deleteChat(id)
        assertTrue(repo.search("zebra").isEmpty())
        assertTrue(repo.messages(id).first().isEmpty())
    }

    @Test
    fun deletingFolder_keepsItsChats() = runTest {
        val folder = repo.createFolder("Cooking")
        val chat = repo.createChat("Pasta")
        repo.moveToFolder(chat, folder)
        assertEquals(folder, repo.chats.first().single().folderId)

        repo.deleteFolder(folder)
        val after = repo.chats.first().single()
        assertEquals(chat, after.id)
        assertNull(after.folderId)
    }

    @Test
    fun pinAndRename() = runTest {
        val chat = repo.createChat("x")
        repo.setPinned(chat, true)
        repo.rename(chat, "  Lens prices  ")
        val item = repo.chats.first().single()
        assertTrue(item.pinned)
        assertEquals("Lens prices", item.title)
        repo.rename(chat, "   ")
        assertEquals("Untitled chat", repo.chats.first().single().title)
    }

    @Test
    fun titleFrom_shortensLongMessages() {
        assertEquals("New chat", ChatRepository.titleFrom("   "))
        assertEquals("First line", ChatRepository.titleFrom("First line\nsecond line"))
        val long = ChatRepository.titleFrom("word ".repeat(30))
        assertTrue(long.endsWith("…"))
        assertTrue(long.length <= 49)
    }
}
