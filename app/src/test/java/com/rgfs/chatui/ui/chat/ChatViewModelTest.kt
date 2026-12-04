package com.rgfs.chatui.ui.chat

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rgfs.chatui.data.AppDatabase
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.MessageEntity
import com.rgfs.chatui.data.SettingsRepository
import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ModelStore
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Turn
import com.rgfs.chatui.llm.samplingFor
import com.rgfs.chatui.llm.ModelFamily
import com.rgfs.chatui.llm.Sampling
import com.rgfs.chatui.llm.TokenEstimator
import com.rgfs.chatui.ledger.Compactor
import com.rgfs.chatui.ledger.Ledger
import com.rgfs.chatui.kiwix.FakeLibrary
import com.rgfs.chatui.memory.Memory
import com.rgfs.chatui.attachments.AttachmentStore
import com.rgfs.chatui.attachments.Attachments
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import androidx.lifecycle.viewModelScope
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.runner.RunWith

/** Streams a thought, then "Hello", then waits for [gate] before " there.". */
private class FakeEngine : LlmEngine {
    val model = LocalModel("/models/gemma-4-E2B-it.litertlm", "Gemma 4 E2B", 2_580_000_000)
    override val state = MutableStateFlow<EngineState>(EngineState.Ready(model, Backend.Gpu, supportsThinking = true, contextTokens = 4096))
    override val estimator = TokenEstimator()
    val calls = mutableListOf<Triple<List<Turn>, String, ReplyOptions>>()
    var gate: CompletableDeferred<Unit>? = null
    val completions = mutableListOf<String>()

    override suspend fun load(model: LocalModel, preferGpu: Boolean, contextTokens: Int) = Unit
    override suspend fun unload() = Unit

    override fun reply(history: List<Turn>, prompt: String, options: ReplyOptions): Flow<ReplyEvent> = flow {
        calls += Triple(history, prompt, options)
        if ("time" in prompt) {
            val (_, activity) = options.tools!!.run("get_time", "{}")
            emit(ReplyEvent.ToolUsed(activity))
        }
        if ("write a file" in prompt) {
            val (_, activity) = options.tools!!.run("create_file", """{"name":"list.md","content":"# List\n- tent"}""")
            emit(ReplyEvent.ToolUsed(activity))
        }
        emit(ReplyEvent.Thought("Let me think."))
        emit(ReplyEvent.Text("Hello"))
        gate?.await()
        emit(ReplyEvent.Text(" there."))
    }

    /** Summaries cite the first turn of whatever block they're asked about. */
    override suspend fun complete(system: String, prompt: String, maxOutputTokens: Int, sampling: Sampling?): String {
        completions += prompt
        val first = Regex("""Turns (\d+)""").find(prompt)!!.groupValues[1]
        return "SUMMARY\n- The user asked about aqueducts [t$first]\nFACTS\n"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ChatViewModelTest {
    companion object {
        // Set once: resetting Main while a reply's coroutine resumes on it fails at random.
        @JvmStatic @BeforeClass fun setMain() = Dispatchers.setMain(Dispatchers.Unconfined)
        @JvmStatic @AfterClass fun resetMain() = Dispatchers.resetMain()
    }

    private lateinit var db: AppDatabase
    private lateinit var repo: ChatRepository
    private lateinit var engine: FakeEngine
    private lateinit var vm: ChatViewModel
    private lateinit var collector: Job
    private lateinit var library: FakeLibrary
    private val scope = CoroutineScope(Dispatchers.Default)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repo = ChatRepository(db.chatDao())
        engine = FakeEngine()
        library = FakeLibrary(
            mapOf("Aqua_Appia" to "<p>The Aqua Appia was the first Roman aqueduct, built in 312 BC by Appius Claudius Caecus.</p>"),
        )
        // Off unless a test turns it on; the settings file outlives a test.
        runBlocking { SettingsRepository(context).setUseLibrary(false) }
        vm = ChatViewModel(
            repo, engine, ModelStore(context), SettingsRepository(context),
            Ledger(db.ledgerDao()), Compactor(db.ledgerDao(), engine), library, Memory(db.memoryDao()),
            Attachments(AttachmentStore(context), db.attachmentDao()),
        )
        // Keep the state flow running, as the screen does.
        collector = scope.launch { vm.state.collect {} }
    }

    @After
    fun tearDown() {
        scope.cancel()
        // Stop the view model's own work before the next test; Main stays set for the whole class.
        vm.viewModelScope.cancel()
        db.close()
    }

    private fun waitFor(condition: (ChatUiState) -> Boolean): ChatUiState =
        runBlocking { withTimeout(10_000) { vm.state.first(condition) } }

    private fun savedMessages(chatId: Long, count: Int): List<MessageEntity> =
        runBlocking { withTimeout(10_000) { repo.messages(chatId).first { it.size == count } } }

    @Test
    fun send_streamsAndSavesTheReplyWithItsThinking() {
        waitFor { it.canSend }
        vm.send("Who built the first Roman aqueduct?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        val saved = savedMessages(chatId, 2)

        assertEquals("Hello there.", saved[1].text)
        assertEquals("Let me think.", saved[1].reasoning)
        assertNotNull(saved[1].reasoningMs)
        assertEquals("Gemma 4 E2B", saved[1].model)
        val (history, prompt, options) = engine.calls.single()
        assertTrue(history.isEmpty())
        assertEquals("Who built the first Roman aqueduct?", prompt)
        assertEquals(samplingFor(ModelFamily.Gemma, options.thinking), options.sampling)
    }

    @Test
    fun followUp_sendsTheEarlierTurns_withoutThinking() {
        waitFor { it.canSend }
        vm.send("First")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        waitFor { it.messages.size == 2 && !it.isGenerating }
        vm.send("Second")
        savedMessages(chatId, 4)

        assertEquals(listOf(Turn(true, "First"), Turn(false, "Hello there.")), engine.calls[1].first)
    }

    @Test
    fun stop_keepsWhatWasWritten() {
        engine.gate = CompletableDeferred()
        waitFor { it.canSend }
        vm.send("Tell me a story")
        waitFor { it.messages.lastOrNull()?.text == "Hello" }
        vm.stop()
        val chatId = vm.state.value.currentChatId!!
        assertEquals("Hello", savedMessages(chatId, 2)[1].text)
    }

    @Test
    fun regenerate_replacesTheLastReply_withTheSameQuestion() {
        waitFor { it.canSend }
        vm.send("Question")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        waitFor { it.messages.size == 2 && !it.isGenerating }
        vm.regenerate()
        runBlocking { withTimeout(10_000) { while (engine.calls.size < 2) kotlinx.coroutines.delay(10) } }
        val saved = savedMessages(chatId, 2)

        assertEquals(listOf("user", "assistant"), saved.map { it.role })
        assertTrue(engine.calls[1].first.isEmpty())
        assertEquals("Question", engine.calls[1].second)
    }

    @Test
    fun edit_rewritesTheMessage_dropsWhatFollowed_andAnswersAgain() {
        waitFor { it.canSend }
        vm.send("First question")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        waitFor { it.messages.size == 2 && !it.isGenerating }
        vm.send("Second question")
        savedMessages(chatId, 4)
        val state = waitFor { it.messages.size == 4 && !it.isGenerating }
        val first = state.messages[0]
        assertTrue(state.canEdit(first))
        assertFalse(state.canEdit(state.messages[1]))

        vm.edit(first.id, "  Better question ")
        runBlocking { withTimeout(10_000) { while (engine.calls.size < 3) kotlinx.coroutines.delay(10) } }
        val saved = savedMessages(chatId, 2)

        assertEquals(listOf("user", "assistant"), saved.map { it.role })
        assertEquals(first.id, saved[0].id)
        assertEquals("Better question", saved[0].text)
        assertTrue(engine.calls[2].first.isEmpty())
        assertEquals("Better question", engine.calls[2].second)
    }

    @Test
    fun reply_keepsGoing_whenTheUserOpensAnotherChat() {
        engine.gate = CompletableDeferred()
        waitFor { it.canSend }
        vm.send("Long answer please")
        val first = waitFor { it.messages.lastOrNull()?.text == "Hello" }.currentChatId!!
        val other = runBlocking { repo.createChat("Another chat") }
        vm.openChat(other)

        val elsewhere = waitFor { it.currentChatId == other }
        assertEquals(first, elsewhere.generatingChatId)
        assertTrue(elsewhere.busyElsewhere)
        assertFalse(elsewhere.canSend)
        assertTrue(elsewhere.messages.none { it.streaming })

        engine.gate!!.complete(Unit)
        assertEquals("Hello there.", savedMessages(first, 2)[1].text)
        assertFalse(waitFor { it.generatingChatId == null }.busyElsewhere)
    }

    // Two exchanges: the button summarizes the first, keeping only the latest word for word.
    @Test
    fun compactNow_worksOnAShortChat() {
        val chatId = runBlocking {
            val id = repo.createChat("Short")
            repo.addMessage(id, "user", "Tell me about Roman aqueducts.")
            repo.addMessage(id, "assistant", "Answer 1.")
            repo.addMessage(id, "user", "And the roads?")
            repo.addMessage(id, "assistant", "Answer 2.")
            id
        }
        waitFor { it.canSend }
        vm.openChat(chatId)
        waitFor { it.currentChatId == chatId && it.messages.size == 4 }
        vm.compactNow()
        val done = waitFor { it.ledger.episodes.isNotEmpty() && !it.compacting }
        assertEquals(1, done.ledger.episodes.size)
        assertEquals(null, done.error)
    }

    @Test
    fun compactNow_summarizesOldTurns_andTheNextReplySeesTheSummaryAndRecall() {
        val chatId = runBlocking {
            val id = repo.createChat("Aqueducts")
            for (i in 1..5) {
                repo.addMessage(id, "user", if (i == 1) "Tell me about Roman aqueducts." else "Question $i about something else entirely.")
                repo.addMessage(id, "assistant", "Answer $i.")
            }
            id
        }
        waitFor { it.canSend }
        vm.openChat(chatId)
        waitFor { it.currentChatId == chatId && it.messages.size == 10 }
        vm.compactNow()

        val compacted = waitFor { it.ledger.episodes.isNotEmpty() && !it.compacting }
        val episode = compacted.ledger.episodes.single()
        assertEquals(1..8, episode.fromTurn..episode.toTurn)
        assertFalse(episode.extractive)
        assertNotNull(compacted.summarizedUpTo)

        vm.send("What about aqueducts outside Rome?")
        savedMessages(chatId, 12)
        val (history, _, options) = engine.calls.last()
        // Turns 1-8 are summarized; only the latest exchange stays word for word.
        assertEquals(2, history.size)
        assertTrue(options.systemInstruction!!.contains("The user asked about aqueducts"))
        assertTrue(options.promptContext!!.contains("Tell me about Roman aqueducts."))
    }

    @Test
    fun library_passagesReachTheModel_andTheSourcesAreSaved() {
        waitFor { it.canSend }
        vm.setUseLibrary(true)
        waitFor { it.useLibrary && it.hasLibrary }
        vm.send("Who built the first Roman aqueduct?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        val saved = savedMessages(chatId, 2)

        val options = engine.calls.single().third
        assertTrue(options.promptContext!!.contains("[1] Aqua Appia"))
        assertTrue(options.promptContext!!.contains("Appius Claudius Caecus"))
        assertEquals("1\tAqua_Appia\tAqua Appia", saved[1].sources)
        assertEquals("Aqua Appia", waitFor { it.messages.size == 2 && !it.isGenerating }.messages[1].sources.single().title)
    }

    @Test
    fun memory_suggestionIsOffered_savedOnRemember_andReachesTheNextReply() {
        waitFor { it.canSend }
        vm.send("My name is Ada and I'm vegetarian. What should I cook tonight?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        val offered = waitFor { it.memorySuggestion != null && !it.isGenerating }.memorySuggestion!!
        assertEquals("My name is Ada and I'm vegetarian.", offered.text)
        // The first reply had nothing to remember yet.
        assertEquals(null, engine.calls.single().third.systemInstruction?.takeIf { "remember" in it })

        vm.rememberSuggestion()
        waitFor { it.memorySuggestion == null }
        runBlocking { withTimeout(10_000) { db.memoryDao().observeAll().first { it.isNotEmpty() } } }

        vm.send("Something quick, please.")
        savedMessages(chatId, 4)
        assertTrue(engine.calls.last().third.systemInstruction!!.contains("- My name is Ada and I'm vegetarian."))
    }

    @Test
    fun memory_dismissedSuggestion_staysHidden_andMemoryOffSendsNothing() {
        runBlocking {
            Memory(db.memoryDao()).remember("I live in Lisbon.")
            SettingsRepository(ApplicationProvider.getApplicationContext()).setUseMemory(false)
        }
        try {
            waitFor { it.canSend }
            vm.send("I prefer short answers.")
            val chatId = waitFor { it.currentChatId != null }.currentChatId!!
            savedMessages(chatId, 2)
            waitFor { it.memorySuggestion != null && !it.isGenerating }
            vm.dismissSuggestion()
            waitFor { it.memorySuggestion == null }
            assertFalse(engine.calls.single().third.systemInstruction.orEmpty().contains("Lisbon"))
        } finally {
            runBlocking { SettingsRepository(ApplicationProvider.getApplicationContext()).setUseMemory(true) }
        }
    }

    @Test
    fun library_off_searchesNothing() {
        waitFor { it.canSend }
        vm.send("Who built the first Roman aqueduct?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        assertTrue(library.queries.isEmpty())
        // Only the date and time go with the message: no library passages.
        val context = engine.calls.single().third.promptContext!!
        assertTrue(context.startsWith("Current date and time: "))
        assertTrue(!context.contains("\n"))
    }

    @Test
    fun tools_areOffered_andWhatTheyDidIsSaved() {
        waitFor { it.canSend }
        vm.send("What time is it?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        val saved = savedMessages(chatId, 2)
        val names = engine.calls.single().third.tools!!.specs.map { it.name }
        // The library is off in this test, so only the other tools are offered.
        assertEquals(listOf("search_chats", "create_file", "get_time", "calculate"), names)
        assertEquals("Checked the time", saved[1].activity)
        assertEquals(listOf("Checked the time"), waitFor { it.messages.size == 2 && !it.isGenerating }.messages[1].activity)
    }

    @Test
    fun finishedReply_keepsItsPlace_withoutBlinking() {
        waitFor { it.canSend }
        val seen = java.util.concurrent.CopyOnWriteArrayList<ChatUiState>()
        // Recording from the start, on the thread each state is made on.
        val watch = scope.launch(Dispatchers.Unconfined, start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { vm.state.collect { seen += it } }
        engine.gate = CompletableDeferred()
        vm.send("Hi")
        val streamingKey = waitFor { it.messages.lastOrNull()?.text == "Hello" }.messages.last().key
        engine.gate!!.complete(Unit)
        val done = waitFor { s -> s.messages.size == 2 && s.messages[1].id > 0 && !s.isGenerating }
        runBlocking { withTimeout(10_000) { while (seen.none { s -> s.messages.size == 2 && s.messages[1].id > 0 }) kotlinx.coroutines.delay(10) } }
        watch.cancel()
        // The saved reply takes the streamed one's place under the same key, so the list keeps the item.
        assertEquals(streamingKey, done.messages[1].key)
        val afterFirstText = seen.dropWhile { s -> s.messages.none { it.role == Role.Assistant && it.text.isNotEmpty() } }
        assertTrue(afterFirstText.isNotEmpty())
        // Never a moment with the reply gone, nor two copies of it.
        afterFirstText.forEach { s ->
            assertEquals(1, s.messages.count { it.role == Role.Assistant })
            assertEquals(s.messages.size, s.messages.map { it.key }.toSet().size)
        }
    }

    @Test
    fun webTools_areOfferedOnlyWhileWebSearchIsOn() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = SettingsRepository(context)
        val web = com.rgfs.chatui.online.WebSearch { error("no network in tests") }
        val withWeb = ChatViewModel(
            repo, engine, ModelStore(context), settings,
            Ledger(db.ledgerDao()), Compactor(db.ledgerDao(), engine), library, Memory(db.memoryDao()),
            Attachments(AttachmentStore(context), db.attachmentDao()), web,
        )
        val watching = scope.launch { withWeb.state.collect {} }
        fun offered(prompt: String): List<String> {
            runBlocking { withTimeout(10_000) { withWeb.state.first { it.canSend && !it.isGenerating } } }
            val before = engine.calls.size
            withWeb.send(prompt)
            runBlocking { withTimeout(10_000) { withWeb.state.first { engine.calls.size > before && !it.isGenerating } } }
            return engine.calls.last().third.tools!!.specs.map { it.name }
        }
        try {
            runBlocking {
                settings.setOnline(true)
                settings.setWebSearch(false)
                withTimeout(10_000) { withWeb.state.first { it.online && !it.webSearch } }
            }
            assertFalse("web_search" in offered("Hi"))
            runBlocking {
                settings.setWebSearch(true)
                withTimeout(10_000) { withWeb.state.first { it.webSearch } }
            }
            assertTrue("web_search" in offered("Hi again"))
        } finally {
            runBlocking {
                settings.setWebSearch(false)
                settings.setOnline(false)
            }
            watching.cancel()
            withWeb.viewModelScope.cancel()
        }
    }

    @Test
    fun textFile_isQuotedForTheModel_andSavedWithTheMessage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "notes.txt").apply { writeText("Buy milk.\nCall Ana.") }
        waitFor { it.canSend }
        vm.attach(listOf(Uri.fromFile(file)))
        val pending = waitFor { it.pending.isNotEmpty() && !it.attaching }.pending.single()
        assertEquals("notes.txt", pending.name)

        vm.send("What's on my list?")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        val prompt = engine.calls.single().second
        assertTrue(prompt.startsWith("File “notes.txt”:\n```txt\nBuy milk.\nCall Ana.\n```"))
        assertTrue(prompt.endsWith("What's on my list?"))
        val shown = waitFor { it.messages.size == 2 && it.messages[0].attachments.isNotEmpty() && !it.isGenerating }
        assertEquals("notes.txt", shown.messages[0].attachments.single().name)
        assertTrue(shown.pending.isEmpty())

        // The next reply's history quotes the file again, so the model still has it.
        vm.send("And the second item?")
        savedMessages(chatId, 4)
        assertTrue(engine.calls.last().first.first().text.contains("Call Ana."))
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun image_isRefused_byAModelThatCantSeeImages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "photo.jpg").apply {
            outputStream().use { android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        }
        waitFor { it.canSend }
        vm.attach(listOf(Uri.fromFile(file)))
        val state = waitFor { it.error != null }
        assertTrue(state.error, state.error!!.contains("can't see images"))
        assertTrue(state.pending.isEmpty())
    }

    @Test
    fun createFileTool_savesTheFileWithTheReply() {
        waitFor { it.canSend }
        vm.send("Please write a file with my packing list.")
        val chatId = waitFor { it.currentChatId != null }.currentChatId!!
        savedMessages(chatId, 2)
        val reply = waitFor { it.messages.size == 2 && it.messages[1].attachments.isNotEmpty() && !it.isGenerating }.messages[1]
        val created = reply.attachments.single()
        assertEquals("list.md", created.name)
        assertTrue(created.createdByReply)
        assertEquals("# List\n- tent", File(created.path).readText())
        assertEquals(listOf("Created “list.md”"), reply.activity)
    }
}
