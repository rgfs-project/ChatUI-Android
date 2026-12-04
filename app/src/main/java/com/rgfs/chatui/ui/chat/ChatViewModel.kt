package com.rgfs.chatui.ui.chat

import com.rgfs.chatui.util.Failures
import android.graphics.Bitmap
import android.net.Uri
import com.rgfs.chatui.attachments.AttachmentException
import com.rgfs.chatui.attachments.AttachmentPrompt
import com.rgfs.chatui.attachments.Attachments
import com.rgfs.chatui.data.AttachmentEntity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.MessageEntity
import com.rgfs.chatui.data.SearchHit
import com.rgfs.chatui.data.Source
import com.rgfs.chatui.data.ZimEntity
import com.rgfs.chatui.kiwix.OfflineLibrary
import com.rgfs.chatui.kiwix.Retrieval
import com.rgfs.chatui.kiwix.Retriever
import com.rgfs.chatui.llm.ModelFamily
import com.rgfs.chatui.tools.AppToolbox
import com.rgfs.chatui.tools.Now
import com.rgfs.chatui.data.MemoryEntity
import com.rgfs.chatui.memory.Memory
import com.rgfs.chatui.online.WebSearch
import com.rgfs.chatui.data.Settings
import com.rgfs.chatui.data.SettingsRepository
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.llm.ModelImportException
import com.rgfs.chatui.llm.ModelStore
import com.rgfs.chatui.llm.ReplyEvent
import com.rgfs.chatui.llm.ReplyOptions
import com.rgfs.chatui.llm.Turn
import com.rgfs.chatui.llm.samplingFor
import com.rgfs.chatui.ledger.Budget
import com.rgfs.chatui.ledger.Compactor
import com.rgfs.chatui.ledger.Ledger
import com.rgfs.chatui.ledger.LedgerSnapshot
import com.rgfs.chatui.ledger.WorkingViewBuilder
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Role { User, Assistant }

/** "Remember “I prefer metric units.”", offered under the message it came from. */
data class MemorySuggestion(val messageId: Long, val text: String)

data class Message(
    val id: Long,
    val role: Role,
    val text: String,
    /** True while the assistant is still writing this message. */
    val streaming: Boolean = false,
    val model: String? = null,
    /** When the message was written, in epoch milliseconds. */
    val createdAt: Long = System.currentTimeMillis(),
    /** The model's reasoning before the answer, if it thought. */
    val thought: String? = null,
    /** How long it thought; null while it is still thinking. */
    val thoughtMillis: Long? = null,
    /** Offline-library articles the reply was given. */
    val sources: List<Source> = emptyList(),
    /** The offline library is being searched for this reply. */
    val searching: Boolean = false,
    /** What the model did with tools, in order ("Searched the library for “aqueducts”"). */
    val activity: List<String> = emptyList(),
    /** Files the user attached, or a reply created. */
    val attachments: List<AttachmentEntity> = emptyList(),
    /**
     * Identifies the message on screen. A reply keeps the key it streamed under once saved, so
     * the list doesn't swap it for a new item (which would blink as it fades in again).
     */
    val key: Long = id,
)

data class ChatUiState(
    val messages: List<Message> = emptyList(),
    val title: String? = null,
    val currentChatId: Long? = null,
    /** A temporary chat is never saved and is gone when the user leaves it. */
    val temporary: Boolean = false,
    val engine: EngineState = EngineState.NoModel,
    val models: List<LocalModel> = emptyList(),
    /** Progress of copying a picked model file, 0 to 1, or null when not copying. */
    val importProgress: Float? = null,
    /** A message for the user about something that went wrong, or null. */
    val error: String? = null,
    /** The user wants models that can reason to think first. */
    val thinking: Boolean = false,
    /** The saved chat a reply is being written for, wherever the user is. */
    val generatingChatId: Long? = null,
    /** A reply is being written in another chat; the phone writes one reply at a time. */
    val busyElsewhere: Boolean = false,
    val chats: List<ChatListItem> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    /** Summaries and facts standing in for this chat's older turns. */
    val ledger: LedgerSnapshot = LedgerSnapshot(),
    /** About how many tokens of the context window this chat fills. */
    val contextUsed: Int = 0,
    /** The context window, in tokens. */
    val contextTokens: Int = Settings().contextTokens,
    /** Older turns of this chat are being summarized. */
    val compacting: Boolean = false,
    /** The offline libraries added (ZIM files). */
    val libraries: List<ZimEntity> = emptyList(),
    /** Search the offline library before answering. */
    val useLibrary: Boolean = true,
    /** Online add-ons are on. */
    val online: Boolean = false,
    /** Search the web before answering (while [online]). */
    val webSearch: Boolean = false,
    /** A sentence of the user's last message worth remembering, offered under it. */
    val memorySuggestion: MemorySuggestion? = null,
    /** Files attached to the message being written, not sent yet. */
    val pending: List<AttachmentEntity> = emptyList(),
    /** A picked file is being copied in. */
    val attaching: Boolean = false,
) {
    /** The loaded model can see images. */
    val supportsImages: Boolean get() = (engine as? EngineState.Ready)?.supportsImages == true

    /** The loaded model can hear, so it can stand in for a missing speech recognizer. */
    val supportsAudio: Boolean get() = (engine as? EngineState.Ready)?.supportsAudio == true

    /** The Library chip shows once a library can be searched. */
    val hasLibrary: Boolean get() = libraries.any { it.enabled && it.hasFullText }

    /** How full the context window is, 0 to 1. */
    val contextFraction: Float get() = (contextUsed.toFloat() / contextTokens.coerceAtLeast(1)).coerceIn(0f, 1f)

    /** The message after which older turns are only in summaries. */
    val summarizedUpTo: Long? get() = ledger.coveredUpToMessageId

    val isGenerating: Boolean get() = messages.lastOrNull()?.streaming == true

    val model: LocalModel?
        get() = when (engine) {
            is EngineState.Ready -> engine.model
            is EngineState.Loading -> engine.model
            is EngineState.Failed -> engine.model
            EngineState.NoModel -> null
        }

    val supportsThinking: Boolean get() = (engine as? EngineState.Ready)?.supportsThinking == true

    /** Sending works once a model is ready or loading (the reply waits for it). */
    val canSend: Boolean get() = !busyElsewhere && (engine is EngineState.Ready || engine is EngineState.Loading)

    /**
     * A sent message can be rewritten while nothing is being written, unless it is already
     * only in summaries (the ledger can't take a turn back).
     */
    fun canEdit(message: Message): Boolean =
        message.role == Role.User && !isGenerating && canSend && (summarizedUpTo.let { it == null || message.id > it })
}

private data class Session(
    val chatId: Long? = null,
    val temporary: Boolean = false,
    /** Messages of a temporary chat, kept only in memory. */
    val temporaryMessages: List<Message> = emptyList(),
    /** Tells temporary chats apart: each new one gets its own. */
    val token: Long = nextToken++,
) {
    companion object {
        private var nextToken = 0L
    }
}

/** The reply being written, and the chat it belongs to. */
private data class Streaming(
    val message: Message,
    val chatId: Long?,
    val temporaryToken: Long?,
    val savedId: Long? = null,
    /** While the reply is saved: the messages saved before it, so its saved copy is the new one. */
    val savedBefore: Set<Long>? = null,
) {
    fun belongsTo(s: Session) = if (temporaryToken != null) s.temporary && s.token == temporaryToken else !s.temporary && s.chatId == chatId
}

/**
 * Chat state backed by Room, with replies from the on-device [LlmEngine]. A reply keeps being written
 * when the user switches to another saved chat (the list shows a dot); leaving a temporary chat
 * stops its reply, since nothing of it is kept.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ChatViewModel(
    private val repository: ChatRepository,
    private val engine: LlmEngine,
    private val modelStore: ModelStore,
    private val settingsRepository: SettingsRepository,
    private val ledger: Ledger,
    private val compactor: Compactor,
    private val library: OfflineLibrary,
    private val memory: Memory,
    private val attachments: Attachments,
    /** Web search; used only while online features are on. */
    private val webSearch: WebSearch? = null,
) : ViewModel() {
    private val pending = MutableStateFlow(emptyList<AttachmentEntity>())
    private val attaching = MutableStateFlow(0)
    private val dismissedSuggestions = MutableStateFlow(emptySet<Long>())
    private val retriever = Retriever(library)
    private val session = MutableStateFlow(Session())
    private val streaming = MutableStateFlow<Streaming?>(null)
    private val importProgress = MutableStateFlow<Float?>(null)
    /** Any step that fails unexpectedly shows its message in the chat instead of crashing the app. */
    private val failed = Failures.handler { error.value = it }
    private val error = MutableStateFlow<String?>(null)
    private val settings = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    private var job: Job? = null
    private var compactJob: Job? = null
    private val compactingChatId = MutableStateFlow<Long?>(null)
    private var tempIds = -1_000L
    /** Saved replies and the keys they streamed under. */
    private val replyKeys = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    private val savedMessages = session.flatMapLatest { s ->
        if (s.chatId == null || s.temporary) {
            flowOf(emptyList())
        } else {
            combine(repository.messages(s.chatId), attachments.forChat(s.chatId)) { list, files ->
                val byMessage = files.groupBy { it.messageId }
                list.map { it.toMessage().copy(attachments = byMessage[it.id].orEmpty()) }
            }
        }
    }
    private val ledgerSnapshot = session.flatMapLatest { s ->
        if (s.chatId == null || s.temporary) flowOf(LedgerSnapshot()) else ledger.observe(s.chatId)
    }
    private val title = session.flatMapLatest { s ->
        if (s.chatId == null) flowOf(null) else repository.chat(s.chatId).map { it?.title }
    }

    val state: StateFlow<ChatUiState> = combine(
        combine(session, savedMessages, streaming, title, ::ChatParts),
        combine(repository.chats, repository.folders, ::Pair),
        combine(engine.state, modelStore.models, importProgress, error, ::ModelParts),
        combine(settings, ledgerSnapshot, compactingChatId, library.files, combine(memory.memories, dismissedSuggestions, pending, attaching, ::MemoryParts), ::LedgerParts),
    ) { parts, (chats, folders), model, (settings, snapshot, compactingId, libraries, memoryParts) ->
        val (memories, dismissed, pendingFiles, attachingCount) = memoryParts
        val s = parts.session
        val contextTokens = (model.engine as? EngineState.Ready)?.contextTokens ?: settings.contextTokens
        val reply = parts.streaming
        // The saved copy of the reply being saved can arrive before its id is known: it's the new one.
        val savedCopy = reply?.savedBefore?.let { before -> parts.saved.lastOrNull { it.role == Role.Assistant && it.id !in before } }
        val base = if (s.temporary) {
            s.temporaryMessages
        } else {
            parts.saved.map { m ->
                when {
                    m.id == savedCopy?.id -> m.copy(key = reply.message.key)
                    else -> replyKeys[m.id]?.let { m.copy(key = it) } ?: m
                }
            }
        }
        val here = reply?.belongsTo(s) == true
        // A finished reply stays on screen until its saved copy takes its place, never neither.
        val handedOver = reply != null && (savedCopy != null || base.any { it.key == reply.message.key || it.id == reply.savedId })
        ChatUiState(
            messages = base + listOfNotNull(reply?.message?.takeIf { here && !handedOver }),
            title = parts.title,
            currentChatId = s.chatId,
            temporary = s.temporary,
            engine = model.engine,
            models = model.models,
            importProgress = model.importProgress,
            error = model.error,
            thinking = settings.thinking,
            generatingChatId = reply?.chatId,
            busyElsewhere = reply != null && !here,
            chats = chats,
            folders = folders,
            ledger = snapshot,
            contextUsed = WorkingViewBuilder.estimate(
                base.toTurns(contextTokens), snapshot.episodes, snapshot.facts, Budget(contextTokens), engine.estimator,
                pinned = if (settings.useMemory && !s.temporary) Memory.instruction(memories) else null,
            ),
            contextTokens = contextTokens,
            compacting = compactingId != null && compactingId == s.chatId && !s.temporary,
            libraries = libraries,
            useLibrary = settings.useLibrary,
            online = settings.online,
            webSearch = settings.webSearch,
            memorySuggestion = if (s.temporary || reply?.belongsTo(s) == true) null else suggestion(base, memories, dismissed),
            pending = pendingFiles,
            attaching = attachingCount > 0,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    // Search across chat titles and message text.
    val searchQuery = MutableStateFlow("")
    val searchResults: StateFlow<List<SearchHit>> = searchQuery
        .debounce(200)
        .mapLatest { q -> if (q.isBlank()) emptyList() else repository.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        // Load the last used model, unless the app already has it loaded.
        viewModelScope.launch(failed) {
            val saved = settingsRepository.settings.first()
            val model = saved.modelPath?.let(modelStore::find) ?: modelStore.models.value.singleOrNull()
            val loaded = (engine.state.value as? EngineState.Ready)?.model ?: (engine.state.value as? EngineState.Loading)?.model
            if (model != null && loaded?.path != model.path) engine.load(model, saved.useGpu, saved.contextTokens)
        }
        // Reload when the processor or the context size changes.
        viewModelScope.launch(failed) {
            settingsRepository.settings.map { it.useGpu to it.contextTokens }.distinctUntilChanged().drop(1).collect { (useGpu, tokens) ->
                val model = state.value.model ?: return@collect
                stop()
                engine.load(model, useGpu, tokens)
            }
        }
    }

    fun send(text: String) {
        val typed = text.trim()
        val current = state.value
        val files = current.pending
        if (typed.isEmpty() && files.isEmpty() || current.isGenerating || !current.canSend || current.attaching) return
        val history = current.messages.toTurns(current.contextTokens)
        val prompt = AttachmentPrompt.compose(typed, files, maxFileChars(current.contextTokens, files))
        pending.value = emptyList()
        error.value = null
        job = viewModelScope.launch(failed) {
            // The user comes first: summarizing can wait.
            compactJob?.cancelAndJoin()
            val s = session.value
            // The chat this reply belongs to, even if the user switches chats while it streams.
            val owner: Session
            if (s.temporary) {
                session.update { it.copy(temporaryMessages = it.temporaryMessages + Message(tempIds--, Role.User, typed, attachments = files)) }
                owner = session.value
            } else {
                val chatId = s.chatId ?: repository.createChat(typed.ifEmpty { files.first().name }).also { id -> session.update { it.copy(chatId = id) } }
                val messageId = repository.addMessage(chatId, "user", typed)
                attachments.save(messageId, files)
                owner = session.value
            }
            reply(history, prompt, owner, imagesOf(files))
        }
    }

    /** The bytes of the images among [files], for a model that can see them. */
    private suspend fun imagesOf(files: List<AttachmentEntity>): List<ByteArray> {
        if (state.value.supportsImages.not()) return emptyList()
        return files.filter { it.isImage }.mapNotNull { runCatching { attachments.bytes(it) }.getOrNull() }
    }

    /** Each text file gets an equal part of 40% of the window. */
    private fun maxFileChars(contextTokens: Int, files: List<AttachmentEntity>): Int {
        val textFiles = files.count { !it.isImage }.coerceAtLeast(1)
        return (contextTokens * FILE_SHARE * engine.estimator.charsPerToken / textFiles).toInt()
    }

    /** Copies picked files in and shows them in the composer until the message is sent. */
    fun attach(uris: List<Uri>) {
        val temporary = session.value.temporary
        viewModelScope.launch(failed) {
            attaching.update { it + 1 }
            try {
                for (uri in uris) {
                    try {
                        val file = attachments.import(uri, temporary)
                        if (file.isImage && !state.value.supportsImages) {
                            attachments.discard(file)
                            error.value = "This model can't see images. Gemma 4 and Gemma 3n can."
                            continue
                        }
                        pending.update { it + file.copy(id = tempIds--) }
                    } catch (e: AttachmentException) {
                        error.value = e.message
                    } catch (e: Exception) {
                        error.value = "Couldn't attach the file: ${e.message ?: e.javaClass.simpleName}"
                    }
                }
            } finally {
                attaching.update { it - 1 }
            }
        }
    }

    /** A photo just taken with the camera. */
    fun attachPhoto(bitmap: Bitmap) {
        val temporary = session.value.temporary
        viewModelScope.launch(failed) {
            try {
                pending.update { it + attachments.importPhoto(bitmap, temporary).copy(id = tempIds--) }
            } catch (e: Exception) {
                error.value = "Couldn't attach the photo: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    fun removePending(id: Long) {
        val file = pending.value.firstOrNull { it.id == id } ?: return
        pending.update { list -> list.filterNot { it.id == id } }
        viewModelScope.launch(failed) { attachments.discard(file) }
    }

    /** Replaces the last reply with a new one for the same question. */
    fun regenerate() {
        val current = state.value
        val last = current.messages.lastOrNull()
        if (current.isGenerating || !current.canSend || last == null || last.role != Role.Assistant) return
        val promptIndex = current.messages.indexOfLast { it.role == Role.User }
        if (promptIndex < 0) return
        val question = current.messages[promptIndex]
        val prompt = AttachmentPrompt.compose(question.text, question.attachments, maxFileChars(current.contextTokens, question.attachments))
        val history = current.messages.subList(0, promptIndex).toTurns(current.contextTokens)
        error.value = null
        job = viewModelScope.launch(failed) {
            compactJob?.cancelAndJoin()
            val s = session.value
            if (s.temporary) {
                session.update { it.copy(temporaryMessages = it.temporaryMessages.filterNot { m -> m.id == last.id }) }
            } else {
                repository.deleteMessage(last.id)
            }
            reply(history, prompt, session.value, imagesOf(question.attachments))
        }
    }

    /** Rewrites a sent message in place, drops everything after it, and answers it again. */
    fun edit(messageId: Long, text: String) {
        val typed = text.trim()
        val current = state.value
        val index = current.messages.indexOfFirst { it.id == messageId }
        val message = current.messages.getOrNull(index) ?: return
        if (!current.canEdit(message) || typed.isEmpty() && message.attachments.isEmpty()) return
        val prompt = AttachmentPrompt.compose(typed, message.attachments, maxFileChars(current.contextTokens, message.attachments))
        val history = current.messages.subList(0, index).toTurns(current.contextTokens)
        error.value = null
        job = viewModelScope.launch(failed) {
            compactJob?.cancelAndJoin()
            val s = session.value
            if (s.temporary) {
                session.update { it.copy(temporaryMessages = it.temporaryMessages.take(index) + message.copy(text = typed)) }
            } else {
                val chatId = s.chatId ?: return@launch
                repository.editMessage(chatId, messageId, typed)
            }
            reply(history, prompt, session.value, imagesOf(message.attachments))
        }
    }

    private suspend fun reply(history: List<Turn>, prompt: String, owner: Session, images: List<ByteArray> = emptyList()) {
        val placeholder = Message(STREAMING_ID, Role.Assistant, "", streaming = true, model = state.value.model?.name, key = tempIds--)
        streaming.value = Streaming(placeholder, if (owner.temporary) null else owner.chatId, if (owner.temporary) owner.token else null)
        try {
            // A model that is still loading is waited for; the reply shows the loading indicator meanwhile.
            val ready = when (val e = engine.state.first { it !is EngineState.Loading }) {
                is EngineState.Ready -> e
                is EngineState.Failed -> { error.value = e.reason; return }
                else -> { error.value = NO_MODEL; return }
            }
            val thinking = settings.value.thinking && ready.supportsThinking
            val started = System.currentTimeMillis()
            fun elapsed() = System.currentTimeMillis() - started
            streaming.update { it?.copy(message = it.message.copy(model = ready.model.name)) }
            val options = ReplyOptions(thinking, samplingFor(ready.model.family, thinking), images = images)
            val chatId = owner.chatId.takeUnless { owner.temporary }
            val budget = Budget(ready.contextTokens)
            val searchWeb = webSearch != null && settings.value.online && settings.value.webSearch
            val libraryRetrieval = if (settings.value.useLibrary && library.files.value.any { it.enabled && it.hasFullText }) {
                streaming.update { it?.copy(message = it.message.copy(searching = true)) }
                try {
                    retriever.retrieve(prompt, if (searchWeb) budget.library / 2 else budget.library, engine.estimator)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A library that can't be read shouldn't stop the reply.
                    null
                } finally {
                    streaming.update { it?.copy(message = it.message.copy(searching = false)) }
                }
            } else {
                null
            }
            val webRetrieval = if (searchWeb) {
                streaming.update { it?.copy(message = it.message.copy(searching = true)) }
                try {
                    val room = budget.library - (libraryRetrieval?.let { engine.estimator.estimate(it.context) } ?: 0)
                    webSearch!!.retrieve(prompt, room, engine.estimator, firstNumber = (libraryRetrieval?.sources?.size ?: 0) + 1)
                } finally {
                    streaming.update { it?.copy(message = it.message.copy(searching = false)) }
                }
            } else {
                null
            }
            val retrieval = listOfNotNull(libraryRetrieval, webRetrieval).takeIf { it.isNotEmpty() }?.let { parts ->
                Retrieval(parts.joinToString("\n\n") { it.context }, parts.flatMap { it.sources })
            }
            retrieval?.let { r -> streaming.update { it?.copy(message = it.message.copy(sources = r.sources)) } }
            val pinned = pinnedFor(owner, budget)
            var view = chatId?.let { ledger.view(it, history, prompt, budget, engine.estimator, retrieval?.context, pinned) }
            if (chatId != null && view != null && view.droppedTurns > 0 && settings.value.autoCompact) {
                // The chat no longer fits: summarize its older turns first rather than drop them.
                compactingChatId.value = chatId
                try {
                    compactor.compact(chatId, settings.value.recentExchanges * 2, ready.contextTokens)
                } finally {
                    compactingChatId.value = null
                }
                view = ledger.view(chatId, history, prompt, budget, engine.estimator, retrieval?.context, pinned)
            }
            val tools = if (settings.value.useTools && ready.model.family != ModelFamily.Other) {
                val libraryOn = settings.value.useLibrary && library.files.value.any { it.enabled && it.hasFullText }
                AppToolbox(
                    library = library.takeIf { libraryOn },
                    chats = repository,
                    currentChatId = chatId,
                    onSource = { source ->
                        streaming.update { s ->
                            s?.copy(message = s.message.copy(sources = (s.message.sources + source).distinctBy { it.zimId to it.path }))
                        }
                    },
                    createFile = { name, content ->
                        val file = attachments.create(name, content, owner.temporary).copy(id = tempIds--)
                        streaming.update { s -> s?.copy(message = s.message.copy(attachments = s.message.attachments + file)) }
                        file.name
                    },
                    web = webSearch.takeIf { searchWeb },
                )
            } else {
                null
            }
            // Every message says when "now" is, so any model can answer about the date and time.
            fun withNow(context: String?) = listOfNotNull(Now.line(), context?.takeIf { it.isNotBlank() }).joinToString("\n\n")
            val request = if (view == null) {
                engine.reply(history, prompt, options.copy(promptContext = withNow(retrieval?.context), tools = tools))
            } else {
                engine.reply(view.history, prompt, options.copy(systemInstruction = view.systemInstruction, promptContext = withNow(view.promptContext), tools = tools))
            }
            request.collect { event ->
                streaming.update { s ->
                    s ?: return@update null
                    val m = s.message
                    s.copy(
                        message = when (event) {
                            is ReplyEvent.Thought -> m.copy(thought = m.thought.orEmpty() + event.text)
                            // The first words of the answer end the thinking.
                            is ReplyEvent.Text -> m.copy(text = m.text + event.text, thoughtMillis = m.thoughtMillis ?: m.thought?.let { elapsed() })
                            is ReplyEvent.Usage -> m
                            is ReplyEvent.ToolUsed -> m.copy(activity = m.activity + event.activity.label)
                        },
                    )
                }
            }
            streaming.update { s -> s?.copy(message = s.message.copy(thoughtMillis = s.message.thoughtMillis ?: s.message.thought?.let { elapsed() })) }
            if (chatId != null) compactSoon = chatId
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            error.value = "The model stopped with an error: ${t.message ?: t.javaClass.simpleName}"
        } finally {
            // Save whatever was written, also when the user pressed Stop.
            withContext(NonCancellable) { finishReply(owner) }
            compactSoon?.let { id ->
                compactSoon = null
                if (settings.value.autoCompact) compact(id, force = false)
            }
        }
    }

    /** A chat that just got a reply; checked for compaction once the reply is saved. */
    private var compactSoon: Long? = null

    /** Summarizes the current chat's older turns now. */
    fun compactNow() {
        val s = session.value
        if (s.temporary || s.chatId == null || state.value.isGenerating) return
        compact(s.chatId, force = true)
    }

    /**
     * Summarizes [chatId]'s older turns in the background, if it fills more than three quarters of
     * the window (or always when [force]d). A message sent meanwhile cancels it.
     */
    private fun compact(chatId: Long, force: Boolean) {
        if (compactJob?.isActive == true) return
        compactJob = viewModelScope.launch(failed) {
            val ready = engine.state.value as? EngineState.Ready ?: run {
                if (force) error.value = "Load a model to summarize."
                return@launch
            }
            val budget = Budget(ready.contextTokens)
            if (!force) {
                val turns = repository.messages(chatId).first().map { Turn(it.role == "user", it.text) }
                if (ledger.estimate(chatId, turns, budget, engine.estimator) <= budget.available * COMPACT_AT) return@launch
            }
            compactingChatId.value = chatId
            try {
                // Asked for: everything but the latest exchange. Automatic: keep the usual recent turns.
                val keep = if (force) 2 else settings.value.recentExchanges * 2
                val covered = compactor.compact(chatId, keep, ready.contextTokens)
                if (force && covered == 0) error.value = "Nothing older to summarize yet."
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (force) error.value = "Couldn't summarize: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                compactingChatId.value = null
            }
        }
    }

    private suspend fun finishReply(owner: Session) {
        val current = streaming.value
        val reply = current?.message
        if (reply == null || reply.text.isBlank()) {
            streaming.value = null
            return
        }
        val thought = reply.thought?.takeIf { it.isNotBlank() }
        val done = reply.copy(streaming = false, searching = false, thought = thought)
        if (!owner.temporary && owner.chatId != null) {
            // Shown as finished while it's saved; the saved copy replaces it under the same key.
            val before = repository.messages(owner.chatId).first().map { it.id }.toSet()
            streaming.value = current.copy(message = done, savedBefore = before)
            val id = try {
                repository.addMessage(
                    owner.chatId, "assistant", reply.text,
                    reasoning = thought, model = reply.model, reasoningMs = reply.thoughtMillis, sources = reply.sources,
                    activity = reply.activity,
                )
            } catch (e: Exception) {
                streaming.value = null
                throw e
            }
            replyKeys[id] = reply.key
            streaming.value = current.copy(message = done, savedId = id, savedBefore = before)
            attachments.save(id, reply.attachments)
            if (session.value.chatId == owner.chatId && !session.value.temporary) {
                withTimeoutOrNull(2_000) { savedMessages.first { list -> list.any { it.id == id } } }
            }
            streaming.update { if (it?.savedId == id) null else it }
        } else {
            if (session.value.temporary && session.value.token == owner.token) {
                // Only while the user is still in the same temporary chat; otherwise it is gone.
                session.update { it.copy(temporaryMessages = it.temporaryMessages + done.copy(id = tempIds--)) }
            }
            streaming.value = null
        }
    }

    /** Writes down recorded speech (WAV) with the loaded model. */
    suspend fun transcribe(wav: ByteArray): String {
        val current = state.value
        // The model handles one conversation at a time; transcribing would cut a reply short.
        if (current.isGenerating || current.busyElsewhere || current.compacting) error("Wait for the reply to finish, then try again.")
        return engine.transcribe(wav)
    }

    fun stop() {
        job?.cancel()
    }

    /** Leaving a temporary chat ends its reply; saved chats keep theirs. */
    private fun leave() {
        val s = session.value
        if (s.temporary && streaming.value?.belongsTo(s) == true) stop()
    }

    /** Starts a new, empty chat. */
    fun newChat(temporary: Boolean = false) {
        leave()
        session.value = Session(temporary = temporary)
    }

    /** Turns the empty new chat into a temporary chat, or back. */
    fun setTemporary(temporary: Boolean) {
        if (state.value.messages.isNotEmpty()) return
        session.value = Session(temporary = temporary)
    }

    fun openChat(id: Long) {
        leave()
        session.value = Session(chatId = id)
    }

    fun selectModel(model: LocalModel) {
        if (state.value.model?.path == model.path && state.value.engine !is EngineState.Failed) return
        stop()
        error.value = null
        viewModelScope.launch(failed) {
            settingsRepository.setModelPath(model.path)
            engine.load(model, settings.value.useGpu, settings.value.contextTokens)
        }
    }

    /** Copies a model file the user picked into the app, then loads it. */
    fun importModel(uri: Uri) {
        if (importProgress.value != null) return
        error.value = null
        viewModelScope.launch(failed) {
            importProgress.value = 0f
            try {
                val model = modelStore.import(uri) { importProgress.value = it }
                importProgress.value = null
                selectModel(model)
            } catch (e: ModelImportException) {
                error.value = e.message
            } catch (e: IOException) {
                error.value = "Couldn't copy the model: ${e.message}"
            } finally {
                importProgress.value = null
            }
        }
    }

    fun setThinking(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setThinking(enabled) }
    fun setUseLibrary(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setUseLibrary(enabled) }
    fun setWebSearch(enabled: Boolean) = viewModelScope.launch(failed) { settingsRepository.setWebSearch(enabled) }

    /** Adds a ZIM file the user picked to the offline library, and turns library search on. */
    fun addLibrary(uri: Uri) = viewModelScope.launch(failed) {
        error.value = null
        try {
            library.add(uri)
            settingsRepository.setUseLibrary(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error.value = e.message ?: "Couldn't add the library."
        }
    }

    fun showError(message: String) {
        error.value = message
    }

    fun dismissError() {
        error.value = null
    }

    fun renameChat(id: Long, title: String) = viewModelScope.launch(failed) { repository.rename(id, title) }
    fun setPinned(id: Long, pinned: Boolean) = viewModelScope.launch(failed) { repository.setPinned(id, pinned) }
    fun moveToFolder(id: Long, folderId: Long?) = viewModelScope.launch(failed) { repository.moveToFolder(id, folderId) }

    fun deleteChat(id: Long) = viewModelScope.launch(failed) {
        if (streaming.value?.chatId == id) stop()
        if (compactingChatId.value == id) compactJob?.cancelAndJoin()
        if (session.value.chatId == id) newChat()
        repository.deleteChat(id)
    }

    fun createFolder(name: String, thenMoveChat: Long? = null) = viewModelScope.launch(failed) {
        val folderId = repository.createFolder(name)
        if (thenMoveChat != null) repository.moveToFolder(thenMoveChat, folderId)
    }

    fun renameFolder(id: Long, name: String) = viewModelScope.launch(failed) { repository.renameFolder(id, name) }
    fun deleteFolder(id: Long) = viewModelScope.launch(failed) { repository.deleteFolder(id) }

    /** The chat as the model reads it: user messages with their files quoted. */
    private fun List<Message>.toTurns(contextTokens: Int) = filterNot { it.streaming }.map {
        val text = if (it.role == Role.User) AttachmentPrompt.compose(it.text, it.attachments, maxFileChars(contextTokens, it.attachments)) else it.text
        Turn(fromUser = it.role == Role.User, text = text)
    }

    private data class ChatParts(
        val session: Session,
        val saved: List<Message>,
        val streaming: Streaming?,
        val title: String?,
    )

    private data class LedgerParts(
        val settings: Settings,
        val snapshot: LedgerSnapshot,
        val compactingChatId: Long?,
        val libraries: List<ZimEntity>,
        val memory: MemoryParts,
    )

    private data class MemoryParts(
        val memories: List<MemoryEntity>,
        val dismissed: Set<Long>,
        val pending: List<AttachmentEntity>,
        val attaching: Int,
    )

    private fun suggestion(messages: List<Message>, memories: List<MemoryEntity>, dismissed: Set<Long>): MemorySuggestion? {
        val last = messages.lastOrNull { it.role == Role.User } ?: return null
        if (last.id in dismissed) return null
        val text = Memory.suggest(last.text) ?: return null
        if (memories.any { it.text.equals(text, ignoreCase = true) }) return null
        return MemorySuggestion(last.id, text)
    }

    /** Saves the offered sentence to memory. */
    fun rememberSuggestion() {
        val offered = state.value.memorySuggestion ?: return
        dismissedSuggestions.update { it + offered.messageId }
        viewModelScope.launch(failed) { memory.remember(offered.text) }
    }

    fun dismissSuggestion() {
        val offered = state.value.memorySuggestion ?: return
        dismissedSuggestions.update { it + offered.messageId }
    }

    /** What the model is given from memory: the newest memories that fit their share. */
    private suspend fun pinnedFor(owner: Session, budget: Budget): String? {
        if (owner.temporary || !settings.value.useMemory) return null
        val all = memory.all()
        var kept = all
        while (kept.isNotEmpty() && engine.estimator.estimate(Memory.instruction(kept).orEmpty()) > budget.pinned) kept = kept.drop(1)
        return Memory.instruction(kept)
    }

    private data class ModelParts(
        val engine: EngineState,
        val models: List<LocalModel>,
        val importProgress: Float?,
        val error: String?,
    )

    private fun MessageEntity.toMessage() = Message(
        id = id,
        role = if (role == "user") Role.User else Role.Assistant,
        text = text,
        model = model,
        createdAt = createdAt,
        thought = reasoning,
        thoughtMillis = reasoningMs,
        sources = Source.decode(sources),
        activity = activity?.lines()?.filter { it.isNotBlank() }.orEmpty(),
    )

    companion object {
        private const val STREAMING_ID = Long.MIN_VALUE
        private const val NO_MODEL = "Add a model to start chatting."
        /** At most this share of the window goes to a message's text files. */
        private const val FILE_SHARE = 0.4f

        /** Background summarizing starts above this share of the window. */
        private const val COMPACT_AT = 0.75
    }
}
