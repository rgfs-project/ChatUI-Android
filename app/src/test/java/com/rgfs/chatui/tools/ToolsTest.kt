package com.rgfs.chatui.tools

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.kiwix.FakeLibrary
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolsTest {
    @Test
    fun calculator_doesArithmeticExactly() {
        fun calc(e: String) = Calculator.format(Calculator.evaluate(e))
        assertEquals("7", calc("1 + 2 * 3"))
        assertEquals("9", calc("(1 + 2) * 3"))
        assertEquals("0.3", calc("0.1 + 0.2"))
        assertEquals("-8", calc("-2^3"))
        assertEquals("512", calc("2^3^2"))
        assertEquals("1234.5", calc("1,234.5"))
        assertEquals("12", calc("sqrt(144)"))
        assertEquals("16.6666666667", calc("50 ÷ 3"))
        assertEquals("2", calc("17 % 5"))
        assertThrows(CalculatorException::class.java) { Calculator.evaluate("1 / 0") }
        assertThrows(CalculatorException::class.java) { Calculator.evaluate("2 +") }
        assertThrows(CalculatorException::class.java) { Calculator.evaluate("exec(1)") }
    }

    private val library = FakeLibrary(
        mapOf(
            "Aqua_Appia" to "<p>The Aqua Appia was the first Roman aqueduct, built in 312 BC.</p>",
            "Pizza" to "<p>Pizza is a dish of Italian origin.</p>",
        ),
    )

    @Test
    fun kiwixTools_searchThenRead_recordTheSource() = runBlocking {
        val sources = mutableListOf<Source>()
        val box = AppToolbox(library, null, null, onSource = { sources += it })
        assertEquals(listOf("kiwix_search", "kiwix_read", "get_time", "calculate"), box.specs.map { it.name })

        val (found, searched) = box.run("kiwix_search", """{"query":"Roman aqueduct"}""")
        assertEquals("Searched the library for “Roman aqueduct”", searched.label)
        val first = JSONObject(found).getJSONArray("results").getJSONObject(0)
        assertEquals("Aqua_Appia", first.getString("path"))

        // Small models pass the title instead of the path; that works too.
        val (read, readActivity) = box.run("kiwix_read", """{"path":"Aqua Appia"}""")
        assertTrue(JSONObject(read).getString("text").contains("first Roman aqueduct"))
        assertEquals("Read “Aqua Appia”", readActivity.label)
        assertEquals(listOf(Source(1, "Aqua_Appia", "Aqua Appia")), sources)
    }

    @Test
    fun tools_reportErrorsAsJson_insteadOfThrowing() = runBlocking {
        val box = AppToolbox(library, null, null, onSource = {})
        assertTrue(JSONObject(box.run("calculate", """{"expression":"2 +"}""").first).has("error"))
        assertTrue(JSONObject(box.run("kiwix_read", """{"path":"Nowhere_at_all"}""").first).has("error"))
        assertTrue(JSONObject(box.run("no_such_tool", "{}").first).has("error"))
        assertTrue(JSONObject(box.run("calculate", "not json").first).has("error"))
        assertEquals("4", JSONObject(box.run("calculate", """{"expression":"2+2"}""").first).getString("result"))
        assertTrue(JSONObject(box.run("get_time", "{}").first).has("time_zone"))
    }

    @Test
    fun searchChats_leavesOutTheCurrentChat() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val repo = ChatRepository(db.chatDao())
            val here = repo.createChat("Sourdough here").also { repo.addMessage(it, "user", "sourdough starter") }
            repo.createChat("Sourdough before").also { repo.addMessage(it, "user", "my sourdough smells of acetone") }
            val box = AppToolbox(null, repo, currentChatId = here, onSource = {})
            assertFalse(box.specs.any { it.name.startsWith("kiwix") })
            val results = JSONObject(box.run("search_chats", """{"query":"sourdough"}""").first).getJSONArray("results")
            assertEquals(1, results.length())
            assertEquals("Sourdough before", results.getJSONObject(0).getString("chat"))
        } finally {
            db.close()
        }
    }

    @Test
    fun createFile_savesThroughTheCallback_andRefusesEmptyContent() = kotlinx.coroutines.runBlocking {
        val saved = mutableListOf<Pair<String, String>>()
        val toolbox = AppToolbox(null, null, null, onSource = {}, createFile = { name, content -> saved += name to content; "notes.md" })
        assertTrue(toolbox.specs.any { it.name == "create_file" })
        val (result, activity) = toolbox.run("create_file", """{"name":"notes.md","content":"Hello"}""")
        assertEquals(listOf("notes.md" to "Hello"), saved)
        assertEquals("notes.md", org.json.JSONObject(result).getString("saved"))
        assertEquals("Created “notes.md”", activity.label)
        val (empty, _) = toolbox.run("create_file", """{"name":"x.md","content":"  "}""")
        assertTrue(org.json.JSONObject(empty).has("error"))
        // Without a place to save, the tool isn't offered.
        assertTrue(AppToolbox(null, null, null, onSource = {}).specs.none { it.name == "create_file" })
    }
}
