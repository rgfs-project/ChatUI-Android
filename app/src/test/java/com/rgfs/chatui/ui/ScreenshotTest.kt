package com.rgfs.chatui.ui

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.rgfs.chatui.ChatApplication
import com.rgfs.chatui.MainActivity
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.SearchHit
import com.rgfs.chatui.data.ThemeMode
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.Backend
import com.rgfs.chatui.ui.chat.ChatScreen
import androidx.compose.ui.unit.dp
import com.rgfs.chatui.data.AttachmentEntity
import com.rgfs.chatui.data.AttachmentInChat
import com.rgfs.chatui.ui.chat.AttachSheetContent
import com.rgfs.chatui.ui.chat.ListeningPanel
import com.rgfs.chatui.ui.files.FilesContent
import com.rgfs.chatui.benchmark.BenchmarkResult
import com.rgfs.chatui.online.Download
import com.rgfs.chatui.online.KiwixCatalog
import com.rgfs.chatui.online.ModelCatalog
import com.rgfs.chatui.ui.online.CatalogContent
import com.rgfs.chatui.ui.online.GetModelsContent
import com.rgfs.chatui.ui.settings.BenchmarkContent
import androidx.compose.foundation.layout.padding
import com.rgfs.chatui.ui.chat.ContextSheetContent
import com.rgfs.chatui.data.EpisodeEntity
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.data.ZimEntity
import com.rgfs.chatui.data.FactEntity
import com.rgfs.chatui.ledger.LedgerSnapshot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToNode
import com.rgfs.chatui.ui.chat.ChatUiState
import com.rgfs.chatui.ui.chat.Message
import com.rgfs.chatui.ui.chat.MemorySuggestion
import com.rgfs.chatui.ui.chat.Role
import com.rgfs.chatui.ui.chatlist.ChatList
import com.rgfs.chatui.ui.chatlist.ChatListActions
import com.rgfs.chatui.ui.chatlist.ChatListDialog
import com.rgfs.chatui.ui.theme.ChatUITheme
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders screens to app/build/outputs/roborazzi so they can be looked at without a phone. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val ready = EngineState.Ready(LocalModel("/models/gemma-4-E2B-it.litertlm", "Gemma 4 E2B", 2_580_000_000), Backend.Gpu, supportsThinking = true, contextTokens = 4096)

    private val conversation = ChatUiState(
        engine = ready,
        title = "Canon ED lenses",
        currentChatId = 1,
        messages = listOf(
            Message(1, Role.User, "How much does a Canon ED lens cost?", createdAt = 1_793_000_000_000),
            Message(
                2, Role.Assistant,
                "It depends on the lens. Canon used the ED (extra-low dispersion) label on older FD lenses; " +
                    "today they say UD. Used FD lenses with ED glass usually sell for a few hundred dollars, " +
                    "while long telephotos cost much more.",
                model = "Gemma 4 E2B",
                createdAt = 1_793_000_020_000,
                thought = "The user asks about Canon ED lenses. ED is the older FD-era label; prices vary by focal length.",
                thoughtMillis = 4_200,
            ),
            Message(3, Role.User, "Which one would you get for portraits?", createdAt = 1_793_090_000_000),
        ),
    )

    private val day = 86_400_000L
    private val now = System.currentTimeMillis()
    private val chats = listOf(
        ChatListItem(1, "Canon ED lenses", null, pinned = true, updatedAt = now),
        ChatListItem(3, "Roman aqueducts", null, pinned = false, updatedAt = now - 1000),
        ChatListItem(5, "Why is the sky blue at noon but red at sunset?", null, pinned = false, updatedAt = now - 2000),
        ChatListItem(2, "Sourdough starter smells like acetone", 1, pinned = false, updatedAt = now - day),
        ChatListItem(4, "Packing list for a weekend hike", null, pinned = false, updatedAt = now - day),
        ChatListItem(6, "Convert 350°F to Celsius", null, pinned = false, updatedAt = now - 4 * day),
        ChatListItem(7, "Train times Zürich to Bern", null, pinned = false, updatedAt = now - 60 * day),
    )

    private fun chat(dark: Boolean, state: ChatUiState) = compose.setContent {
        ChatUITheme(themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
            ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
        }
    }

    // A streaming reply that grows past the screen goes on below it, as in Gemini: the question
    // stays at the top, frame by frame, and the jump button leads to the newest text.
    @Test fun longReplyGoesOnBelowWithoutMoving() {
        val question = Message(1, Role.User, "Tell me about Roman roads.")
        var state by mutableStateOf(ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question)))
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun top() = compose.onNodeWithText("Tell me about Roman roads.").fetchSemanticsNode().boundsInRoot.top
        val tops = mutableListOf<Float>()
        var text = ""
        for (i in 1..40) {
            text += "Paragraph $i about Roman roads, their layers of gravel and stone, and the milestones along them.\n\n"
            compose.runOnUiThread { state = state.copy(messages = listOf(question, Message(Long.MIN_VALUE, Role.Assistant, text, streaming = true, key = -9))) }
            repeat(4) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                compose.mainClock.advanceTimeByFrame()
                if (i > 2) tops += top()
            }
        }
        compose.runOnUiThread { state = state.copy(messages = listOf(question, Message(2, Role.Assistant, text, key = -9))) }
        repeat(30) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeByFrame()
            tops += top()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("question moved: ${tops.distinct()}", tops.distinct().size == 1)
        compose.onNodeWithText("Paragraph 40", substring = true).assertIsNotDisplayed()
        compose.onNodeWithContentDescription("Scroll to latest message").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Paragraph 40", substring = true).assertIsDisplayed()
    }

    // As in Gemini: a new message moves to the top of the screen and the reply streams in below
    // it, its newest words dim and brightening.
    @Test fun newExchangeStartsAtTop() {
        val earlier = conversation.messages
        var state by mutableStateOf(conversation)
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
            }
        }
        compose.waitForIdle()
        val question = Message(100, Role.User, "Not much")
        state = state.copy(messages = earlier + question + Message(101, Role.Assistant, "", streaming = true))
        compose.waitForIdle()
        state = state.copy(messages = earlier + question + Message(101, Role.Assistant, "Fair enough! Sometimes it's nice to just take it easy.", streaming = true))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { state = state.copy(
            messages = earlier + question + Message(
                101,
                Role.Assistant,
                "Fair enough! Sometimes it's nice to just take it easy.\n\nIf you feel like chatting later, working through a puzzle, or just passing the time, I'm right here.",
                streaming = true,
            ),
        ) }
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        // A few frames in: the new paragraph is still dim, partway to full.
        repeat(10) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/streaming_fade.png")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        // The question sits near the top, under the top bar, with the reply below it.
        val top = compose.onNodeWithText("Not much").fetchSemanticsNode().boundsInRoot.top
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        assertTrue("question at $top of $height", top < height * 0.25f)
        compose.onNodeWithText("Fair enough", substring = true).assertIsDisplayed()
    }

    // Frame by frame, the question stays put while its reply streams in and when it finishes:
    // nothing jumps or jitters.
    @Test fun exchangeHoldsStillWhileStreamingAndFinishing() {
        val earlier = conversation.messages
        var state by mutableStateOf(conversation)
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
            }
        }
        compose.waitForIdle()
        val question = Message(100, Role.User, "OK")
        state = state.copy(messages = earlier + question + Message(Long.MIN_VALUE, Role.Assistant, "", streaming = true, key = -7))
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        fun top() = compose.onNodeWithText("OK").fetchSemanticsNode().boundsInRoot.top
        val tops = mutableListOf<Float>()
        fun frames(n: Int) = repeat(n) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeByFrame()
            tops += top()
        }
        frames(30)
        val words = "Understood. It is Thursday, December 3, 2026, at 19:08 in the Pacific time zone. If you're just acknowledging things or finishing up for now, that's perfectly fine. Let me know if anything else comes up!".split(" ")
        var text = ""
        for (w in words) {
            text += (if (text.isEmpty()) "" else " ") + w
            compose.runOnUiThread { state = state.copy(messages = earlier + question + Message(Long.MIN_VALUE, Role.Assistant, text, streaming = true, key = -7)) }
            frames(3)
        }
        // Saved: a real id, the same key, and the actions row under it.
        compose.runOnUiThread { state = state.copy(messages = earlier + question + Message(101, Role.Assistant, text, key = -7)) }
        frames(60)
        compose.mainClock.autoAdvance = true
        java.io.File("build/tops.txt").writeText(tops.joinToString("\n"))
        val settled = tops.last()
        val moved = tops.drop(30).mapIndexedNotNull { i, t -> if (kotlin.math.abs(t - settled) > 1f) "frame $i: $t" else null }
        assertTrue("question moved (settled at $settled): $moved", moved.isEmpty())
        val height = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        assertTrue("question at $settled of $height", settled < height * 0.25f)
    }

    // A reply taller than the screen: its actions appearing at the end don't push the text up.
    @Test fun finishingALongReplyMovesNothing() {
        val question = Message(1, Role.User, "Tell me about Roman roads.")
        var text = ""
        for (i in 1..30) text += "Paragraph $i about Roman roads, their layers of gravel and stone.\n\n"
        text += "The last paragraph."
        var state by mutableStateOf(ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, Message(Long.MIN_VALUE, Role.Assistant, text, streaming = true, key = -3))))
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
            }
        }
        compose.waitForIdle()
        fun lastTop() = compose.onNodeWithText("The last paragraph.").fetchSemanticsNode().boundsInRoot.top
        val before = lastTop()
        state = state.copy(messages = listOf(question, Message(2, Role.Assistant, text, key = -3)))
        compose.waitForIdle()
        assertEquals(before, lastTop(), 1f)
        compose.onNodeWithContentDescription("Copy").assertIsDisplayed()
    }

    // Streaming state changes the screen must survive: a reply regenerated (text gets shorter),
    // chats switched mid-reply, everything cleared, a message deleted, and very fast pieces.
    @Test fun streamingSurvivesStateChanges() {
        var state by mutableStateOf(ChatUiState(engine = ready, currentChatId = 1))
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                ChatScreen(state, showMenuButton = true, onMenu = {}, onNewChat = {}, onSetTemporary = {}, onSelectModel = {}, onSend = {}, onStop = {})
            }
        }
        val q = Message(1, Role.User, "Explain **sushi**")
        var text = ""
        for (i in 1..40) {
            text += listOf("Sushi ", "is **rice** ", "`code` ", "\n\n- item ", "| a | b |\n", "```kotlin\nval x = 1", "\n```\n", "[1] ").random()
            state = state.copy(messages = listOf(q, Message(2, Role.Assistant, text, streaming = true)))
            if (i % 3 == 0) compose.waitForIdle()
        }
        // Regenerated: the reply starts again, shorter.
        state = state.copy(messages = listOf(q, Message(2, Role.Assistant, "Again", streaming = true)))
        compose.waitForIdle()
        // Another chat opened mid-reply, then an empty new chat, then back with the reply gone.
        state = state.copy(currentChatId = 2, messages = conversation.messages)
        compose.waitForIdle()
        state = state.copy(currentChatId = null, messages = emptyList())
        compose.waitForIdle()
        state = state.copy(currentChatId = 1, messages = listOf(q))
        compose.waitForIdle()
        state = state.copy(messages = listOf(q, Message(3, Role.Assistant, "Done.", streaming = false)))
        compose.waitForIdle()
        compose.onNodeWithText("Done.").assertIsDisplayed()
    }

    @Test fun chat_light() { chat(false, conversation); compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_light.png") }
    @Test fun chat_dark() { chat(true, conversation); compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_dark.png") }
    @Test fun empty_light() { chat(false, ChatUiState(engine = ready)); compose.onRoot().captureRoboImage("build/outputs/roborazzi/empty_light.png") }
    @Test fun temporary_dark() { chat(true, ChatUiState(engine = ready, temporary = true)); compose.onRoot().captureRoboImage("build/outputs/roborazzi/temporary_dark.png") }

    // First start: no model on the phone yet.
    @Test fun noModel() { chat(false, ChatUiState()); compose.onRoot().captureRoboImage("build/outputs/roborazzi/no_model.png") }

    // Gemma is still thinking: "Thinking…" with the expressive loading indicator, the answer not started.
    @Test fun thinking() {
        val question = Message(1, Role.User, "Plan a three-day trip to Kyoto in autumn", createdAt = 1_793_000_000_000)
        val reply = Message(2, Role.Assistant, "", streaming = true, model = "Gemma 4 E2B", createdAt = 1_793_000_001_000, thought = "Autumn leaves peak in mid-November…")
        chat(false, ChatUiState(engine = ready, thinking = true, messages = listOf(question, reply)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/thinking.png")
    }

    private fun list(hits: List<SearchHit> = emptyList()) = compose.setContent {
        ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                ChatList(
                    chats = chats,
                    folders = listOf(FolderEntity(1, "Cooking", 0)),
                    currentChatId = 3,
                    searchResults = hits,
                    actions = NoActions,
                    modifier = Modifier.fillMaxHeight(),
                )
                }
            }
        }
    }

    @Test fun chatList() { list(); compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_list.png") }

    @Test fun chatList_noFolders() {
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column { ChatList(chats.map { it.copy(folderId = null) }, emptyList(), 3, emptyList(), NoActions, modifier = Modifier.fillMaxHeight()) }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_list_dark.png")
    }

    @Test fun chatList_search() {
        list(listOf(SearchHit(2, "Sourdough starter smells like acetone", "…My starter smells like acetone, is that normal?")))
        // The search bar is always there; tapping it focuses the field.
        compose.onNode(hasSetTextAction()).performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasSetTextAction()).performTextInput("aceton")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_list_search.png")
    }

    // System font size at 200%: rows must grow, not clip.
    @Test fun chatList_largeFont() {
        RuntimeEnvironment.setFontScale(2f)
        list()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_list_font200.png")
    }

    @Test fun chat_largeFont() {
        RuntimeEnvironment.setFontScale(2f)
        chat(false, conversation)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_font200.png")
    }

    // A long chat: older turns summarized, the meter near the threshold.
    private val summarized = conversation.copy(
        ledger = LedgerSnapshot(
            episodes = listOf(
                EpisodeEntity(
                    id = 1, chatId = 1, fromTurn = 1, toTurn = 2, fromMessageId = 1, toMessageId = 2, startedAt = 1_793_000_000_000,
                    summary = "- Asked what a Canon ED lens costs [t1]\n- ED is the FD-era name for UD glass; used FD lenses sell for a few hundred dollars [t2]",
                    createdAt = 0,
                ),
                EpisodeEntity(
                    id = 2, chatId = 1, fromTurn = 3, toTurn = 8, fromMessageId = 3, toMessageId = 8, startedAt = 1_793_000_000_000,
                    summary = "- Asked: Is the 85mm f/1.2 worth it? [t3]\n- Answered: For portraits, yes. [t4]", extractive = true, createdAt = 0,
                ),
            ),
            facts = listOf(
                FactEntity(id = 1, chatId = 1, type = "preference", subject = "budget", text = "Under 500 dollars [t1]", sourceTurn = 1, createdAt = 0),
                FactEntity(id = 2, chatId = 1, type = "question", subject = "mount", text = "Whether an FD adapter works on the R6 [t2]", sourceTurn = 2, createdAt = 0),
            ),
        ),
        contextUsed = 2_410,
        contextTokens = 4_096,
    )

    @Test fun chat_summarized() { chat(false, summarized.copy(ledger = summarized.ledger.copy(episodes = summarized.ledger.episodes.take(1)))); compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_summarized.png") }

    @Test fun contextSheet() {
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { ContextSheetContent(summarized) {} }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/context_sheet.png")
    }

    @Test fun chat_compacting() {
        chat(true, summarized.copy(compacting = true, ledger = LedgerSnapshot()))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_compacting.png")
    }

    private val wikipedia = ZimEntity(id = 1, uri = "content://x", fileName = "wikipedia_en_all_maxi.zim", title = "Wikipedia", hasFullText = true, addedAt = 0)

    // The library is on: its chip in the composer, sources under the reply.
    @Test fun chat_library() {
        val question = Message(1, Role.User, "Who built the first Roman aqueduct?", createdAt = 1_793_000_000_000)
        val reply = Message(
            2, Role.Assistant,
            "The first Roman aqueduct, the Aqua Appia, was built in 312 BC by the censor Appius Claudius Caecus [1]. " +
                "It ran about 16 km, almost entirely underground [1][2].",
            model = "Gemma 4 E2B", createdAt = 1_793_000_010_000,
            sources = listOf(Source(1, "Aqua_Appia", "Aqua Appia"), Source(1, "Roman_aqueduct", "Roman aqueduct")),
        )
        chat(false, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, reply), libraries = listOf(wikipedia), useLibrary = true))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_library.png")
    }

    // The model used tools: the activity rows sit above the answer.
    @Test fun chat_tools() {
        val question = Message(1, Role.User, "How long ago was the Aqua Appia built?", createdAt = 1_793_000_000_000)
        val reply = Message(
            2, Role.Assistant, "The Aqua Appia was built in 312 BC [1], so it is 2,338 years old this year.",
            model = "Gemma 4 E2B", createdAt = 1_793_000_010_000,
            activity = listOf("Searched the library for “Aqua Appia”", "Read “Aqua Appia”", "Checked the time", "Calculated 2026 + 312 = 2338"),
            sources = listOf(Source(1, "Aqua_Appia", "Aqua Appia")),
        )
        chat(true, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, reply)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/chat_tools.png")
    }

    @Test fun searchingLibrary() {
        val question = Message(1, Role.User, "Who built the first Roman aqueduct?", createdAt = 1_793_000_000_000)
        val reply = Message(2, Role.Assistant, "", streaming = true, searching = true, createdAt = 1_793_000_001_000)
        chat(true, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, reply), libraries = listOf(wikipedia), useLibrary = true))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/searching_library.png")
    }

    // A statement about the user: the Remember chip under it.
    @Test fun rememberSuggestion() {
        val question = Message(1, Role.User, "I'm vegetarian. What can I cook with chickpeas tonight?", createdAt = 1_793_000_000_000)
        val reply = Message(2, Role.Assistant, "A chickpea curry is quick: onion, garlic, tomatoes, spices and a tin of chickpeas.", model = "Gemma 4 E2B", createdAt = 1_793_000_010_000)
        chat(false, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, reply), memorySuggestion = MemorySuggestion(1, "I'm vegetarian.")))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/remember_suggestion.png")
    }

    private val richReply = """
        |## Converting temperatures
        |
        |The formula is **°C = (°F − 32) × 5/9**, so 350 °F is about *177 °C* [1].
        |
        || Oven | °F | °C |
        ||:---|---:|---:|
        || Moderate | 350 | 177 |
        || Hot | 425 | 218 |
        |
        |1. Subtract 32
        |2. Multiply by `5/9`
        |   - [x] works for negatives
        |
        |> Fan ovens run about 20 °C hotter.
        |
        |```kotlin
        |fun toCelsius(f: Double): Double = (f - 32) * 5 / 9 // exact
        |val oven = toCelsius(350.0)
        |```
    """.trimMargin()

    private fun rich(dark: Boolean, name: String) {
        val question = Message(1, Role.User, "Convert 350°F to Celsius, with the code.", createdAt = 1_793_000_000_000)
        val reply = Message(2, Role.Assistant, richReply, model = "Gemma 4 E4B", createdAt = 1_793_000_010_000, sources = listOf(Source(1, "Celsius", "Celsius")))
        chat(dark, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(question, reply)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Config(qualifiers = "w411dp-h1400dp")
    @Test fun richReply_light() = rich(false, "rich_reply_light")

    @Config(qualifiers = "w411dp-h1400dp")
    @Test fun richReply_dark() = rich(true, "rich_reply_dark")

    @Test fun documentCard() {
        val doc = (listOf("# Weekend hike packing list", "", "A list for two days on marked trails.", "") + (1..14).map { "- Item $it" }).joinToString("\n")
        val reply = Message(2, Role.Assistant, "Here is the list:\n\n```markdown\n$doc\n```\n\nTell me if you want it shorter.", model = "Gemma 4 E2B", createdAt = 1_793_000_010_000)
        chat(false, ChatUiState(engine = ready, currentChatId = 1, messages = listOf(Message(1, Role.User, "Make me a packing list.", createdAt = 1_793_000_000_000), reply)))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/document_card.png")
    }

    /** A photo-like test image: a sky-to-sand gradient with a dark "lens" circle. */
    private fun photo(name: String): AttachmentEntity {
        val file = java.io.File(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, name)
        val bitmap = android.graphics.Bitmap.createBitmap(400, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 0f, 300f, 0xFF7FB3E6.toInt(), 0xFFE8C99A.toInt(), android.graphics.Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, 400f, 300f, paint)
        canvas.drawCircle(200f, 160f, 80f, android.graphics.Paint().apply { color = 0xFF2B2B2B.toInt(); isAntiAlias = true })
        canvas.drawCircle(200f, 160f, 45f, android.graphics.Paint().apply { color = 0xFF5A6E8C.toInt(); isAntiAlias = true })
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        return AttachmentEntity(id = name.hashCode().toLong(), kind = AttachmentEntity.KIND_IMAGE, name = name, mime = "image/jpeg", path = file.path, sizeBytes = file.length(), createdAt = 0)
    }

    private fun textFile(name: String, size: Long, created: Boolean = false) =
        AttachmentEntity(id = name.hashCode().toLong(), kind = AttachmentEntity.KIND_TEXT, name = name, mime = "text/plain", path = "/none", sizeBytes = size, text = "", createdByReply = created, createdAt = 0)

    private val vision = ready.copy(model = LocalModel("/models/gemma-4-E4B-it.litertlm", "Gemma 4 E4B", 3_650_000_000), supportsImages = true)

    // Two files waiting in the composer, then a sent message with a photo and a file.
    @Test fun editMessage() {
        val done = conversation.copy(
            messages = conversation.messages + Message(4, Role.Assistant, "The 85mm f/1.2 L.", model = "Gemma 4 E2B", createdAt = 1_793_090_010_000),
        )
        chat(false, done)
        compose.onNodeWithText("Which one would you get for portraits?").performClick()
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/edit_message.png")
    }

    @Test fun attachments() {
        val question = Message(1, Role.User, "What lens is this, and does it match the list?", createdAt = 1_793_000_000_000, attachments = listOf(photo("lens.jpg"), textFile("lens-list.md", 2_400)))
        val reply = Message(
            2, Role.Assistant, "It looks like a **Canon FD 300mm f/2.8 L**: the white barrel and the large front element are typical. It is the third item on your list.",
            model = "Gemma 4 E4B", createdAt = 1_793_000_010_000, attachments = listOf(textFile("lens-notes.md", 830, created = true)),
            activity = listOf("Created “lens-notes.md”"),
        )
        chat(false, ChatUiState(engine = vision, currentChatId = 1, messages = listOf(question, reply), pending = listOf(photo("box.jpg"), textFile("receipt.txt", 12_000))))
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/attachments.png")
    }

    @Test fun attachSheet() {
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                    androidx.compose.foundation.layout.Column {
                        AttachSheetContent(true, library = true, thinking = false, {}, {}, {}, {}, {}, {}, {}, web = true)
                        androidx.compose.material3.HorizontalDivider()
                        AttachSheetContent(false, library = null, thinking = null, {}, {}, {}, {}, {}, {}, {})
                    }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/attach_sheet.png")
    }

    @Test fun voiceMode() {
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                com.rgfs.chatui.ui.chat.VoiceModeContent(
                    phase = com.rgfs.chatui.ui.chat.VoicePhase.Listening,
                    level = 0.6f,
                    status = "How far is the moon?",
                    isError = false,
                    muted = false,
                    onOrb = {}, onMute = {}, onClose = {},
                )
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/voice_mode.png")
    }

    @Test fun listening() {
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                androidx.compose.material3.Surface {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(12.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        for ((level, words) in listOf(0f to "", 0.4f to "What's the weather like in", 0.9f to "What's the weather like in Lisbon tomorrow")) {
                            androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh, shape = androidx.compose.material3.MaterialTheme.shapes.extraLarge) {
                                ListeningPanel(level, words, {}, {})
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(700)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/listening.png")
    }

    @Test fun files() {
        val files = listOf(
            AttachmentInChat(textFile("packing-list.md", 1_800, created = true), 4, "Packing list for a weekend hike"),
            AttachmentInChat(textFile("lens-notes.md", 830, created = true), 1, "Canon ED lenses"),
            AttachmentInChat(photo("lens.jpg"), 1, "Canon ED lenses"),
            AttachmentInChat(textFile("receipt.txt", 12_000), 6, "Convert 350°F to Celsius"),
        )
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) { FilesContent(files, {}, {}, {}) }
        }
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/files.png")
    }

    @Test fun getModels() {
        val offers = ModelCatalog.offers
        val active = listOf(
            Download(1, "/x/" + offers[3].fileName, offers[3].name, 520_000_000, offers[3].sizeBytes, Download.State.Running),
            Download(2, "/x/" + offers[6].fileName, offers[6].name, 0, offers[6].sizeBytes, Download.State.Paused, "Waiting for Wi-Fi"),
        )
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                GetModelsContent(offers, setOf(offers[0].fileName), active, null, {}, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/get_models.png")
    }

    @Test fun catalog() {
        val offers = javaClass.classLoader!!.getResourceAsStream("kiwix_catalog.xml").use { KiwixCatalog.parse(it) }
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Dark, dynamicColor = false) {
                CatalogContent(offers, false, setOf(offers[1].fileName), emptyList(), null, {}, {}, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/catalog_dark.png")
    }

    @Test fun benchmark() {
        val day = 1_796_000_000_000L
        val results = listOf(
            BenchmarkResult("Qwen3 4B UD-Q4_K_XL", "llama.cpp", "CPU", 4096, 342, 61.4, 288, 11.8, 5_570.0, 3_120, day + 60_000),
            BenchmarkResult("Gemma 4 E4B", "LiteRT-LM", "GPU", 4096, 331, 742.0, 301, 21.6, 450.0, 4_410, day),
        )
        compose.setContent {
            ChatUITheme(themeMode = ThemeMode.Light, dynamicColor = false) {
                BenchmarkContent("Qwen3 4B UD-Q4_K_XL", results, running = false, error = null, {}, {}, {})
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/benchmark.png")
    }

    private object NoActions : ChatListActions {
        override fun onQueryChange(query: String) {}
        override fun onNewChat() {}
        override fun onOpenChat(id: Long) {}
        override fun onSetPinned(chat: ChatListItem, pinned: Boolean) {}
        override fun onShowDialog(dialog: ChatListDialog) {}
        override fun onOpenSettings() {}
    }
}

/** The whole app on a tablet: permanent rail, then the settings screen. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.MediumTablet)
class TabletScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun tablet_and_settings() {
        val repo = (RuntimeEnvironment.getApplication() as ChatApplication).chatRepository
        runBlocking {
            // The full sidebar hierarchy: a pinned chat, a folder with a chat, then today's chats.
            val pinned = repo.createChat("Canon ED lenses")
            repo.setPinned(pinned, true)
            val folder = repo.createFolder("Cooking")
            repo.moveToFolder(repo.createChat("Convert 350°F to Celsius"), folder)
            repo.createChat("Packing list for a weekend hike")
            val id = repo.createChat("Roman aqueducts")
            repo.addMessage(id, "user", "Who built the first Roman aqueduct?")
            repo.addMessage(id, "assistant", "The Aqua Appia, built in 312 BC under Appius Claudius Caecus.", model = "Gemma 4 E2B")
        }
        // Room delivers the new chat on its own thread; wait for it to reach the list.
        compose.waitUntilAtLeastOneExists(hasText("Roman aqueducts"), timeoutMillis = 10_000)
        compose.onNodeWithText("Roman aqueducts").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tablet.png")
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings.png")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Add library file"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_long_chats.png")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Use online features"))
        compose.onNodeWithText("Use online features").performClick()
        // The setting is saved on another thread; the rows appear once it's back.
        compose.waitUntil(10_000) { runCatching { compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Wi-Fi only downloads")) }.isSuccess }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_online.png")
        // Settings outlive the test; leave the app offline as it starts.
        runBlocking { (RuntimeEnvironment.getApplication() as ChatApplication).settingsRepository.setOnline(false) }
        runBlocking {
            val memory = (RuntimeEnvironment.getApplication() as ChatApplication).memory
            memory.remember("My name is Ada.")
            memory.remember("I'm vegetarian.")
            memory.remember("I prefer metric units.")
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Memory"))
        compose.onNodeWithText("Memory").performClick()
        compose.waitUntilAtLeastOneExists(hasText("I'm vegetarian."), timeoutMillis = 10_000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/memory.png")
    }
}
