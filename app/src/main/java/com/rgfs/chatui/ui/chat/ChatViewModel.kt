package com.rgfs.chatui.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.data.ChatListItem
import com.rgfs.chatui.data.ChatRepository
import com.rgfs.chatui.data.FolderEntity
import com.rgfs.chatui.data.MessageEntity
import com.rgfs.chatui.data.SearchHit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Role { User, Assistant }

data class Message(
    val id: Long,
    val role: Role,
    val text: String,
    /** True while the assistant is still writing this message. */
    val streaming: Boolean = false,
    val model: String? = null,
    /** When the message was written, in epoch milliseconds. */
    val createdAt: Long = System.currentTimeMillis(),
)

data class ChatUiState(
    val messages: List<Message> = emptyList(),
    val title: String? = null,
    val currentChatId: Long? = null,
    /** A temporary chat is never saved and is gone when the user leaves it. */
    val temporary: Boolean = false,
    val modelName: String = "Gemma 4 E2B",
    val availableModels: List<String> = listOf("Gemma 4 E2B", "Gemma 4 E4B", "Qwen3.5 2B"),
    val chats: List<ChatListItem> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
) {
    val isGenerating: Boolean get() = messages.lastOrNull()?.streaming == true
}

private data class Session(
    val chatId: Long? = null,
    val temporary: Boolean = false,
    /** Messages of a temporary chat, kept only in memory. */
    val temporaryMessages: List<Message> = emptyList(),
)

/**
 * Chat state backed by Room. Replies are still simulated; step 3 replaces [generateReply] with LiteRT-LM.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ChatViewModel(private val repository: ChatRepository) : ViewModel() {
    private val session = MutableStateFlow(Session())
    private val streaming = MutableStateFlow<Message?>(null)
    private val modelName = MutableStateFlow("Gemma 4 E2B")
    private var job: Job? = null
    private var tempIds = -1_000L

    private val savedMessages = session.flatMapLatest { s ->
        if (s.chatId == null || s.temporary) flowOf(emptyList()) else repository.messages(s.chatId).map { list -> list.map { it.toMessage() } }
    }
    private val title = session.flatMapLatest { s ->
        if (s.chatId == null) flowOf(null) else repository.chat(s.chatId).map { it?.title }
    }

    val state: StateFlow<ChatUiState> = combine(
        combine(session, savedMessages, streaming, title, ::ChatParts),
        repository.chats,
        repository.folders,
        modelName,
    ) { parts, chats, folders, model ->
        val base = if (parts.session.temporary) parts.session.temporaryMessages else parts.saved
        ChatUiState(
            messages = base + listOfNotNull(parts.streaming),
            title = parts.title,
            currentChatId = parts.session.chatId,
            temporary = parts.session.temporary,
            modelName = model,
            chats = chats,
            folders = folders,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

    // Search across chat titles and message text.
    val searchQuery = MutableStateFlow("")
    val searchResults: StateFlow<List<SearchHit>> = searchQuery
        .debounce(200)
        .mapLatest { q -> if (q.isBlank()) emptyList() else repository.search(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty() || state.value.isGenerating) return
        val model = modelName.value
        job = viewModelScope.launch {
            val s = session.value
            // The chat this reply belongs to, even if the user switches chats while it streams.
            val chatId: Long?
            if (s.temporary) {
                chatId = null
                session.update { it.copy(temporaryMessages = it.temporaryMessages + Message(tempIds--, Role.User, prompt)) }
            } else {
                chatId = s.chatId ?: repository.createChat(prompt).also { id -> session.update { it.copy(chatId = id) } }
                repository.addMessage(chatId, "user", prompt)
            }
            reply(prompt, chatId, model)
        }
    }

    /** Replaces the last reply with a new one for the same question. */
    fun regenerate() {
        val current = state.value
        val last = current.messages.lastOrNull()
        if (current.isGenerating || last == null || last.role != Role.Assistant) return
        val prompt = current.messages.lastOrNull { it.role == Role.User }?.text ?: return
        val model = modelName.value
        job = viewModelScope.launch {
            val s = session.value
            if (s.temporary) {
                session.update { it.copy(temporaryMessages = it.temporaryMessages.filterNot { m -> m.id == last.id }) }
            } else {
                repository.deleteMessage(last.id)
            }
            reply(prompt, if (s.temporary) null else s.chatId, model)
        }
    }

    private suspend fun reply(prompt: String, chatId: Long?, model: String) {
        val owner = session.value
        streaming.value = Message(STREAMING_ID, Role.Assistant, "", streaming = true, model = model)
        try {
            generateReply(prompt) { chunk ->
                streaming.update { it?.copy(text = it.text + chunk) }
            }
        } finally {
            // Save whatever was written, also when the user pressed Stop.
            withContext(NonCancellable) { finishReply(model, chatId, owner) }
        }
    }

    private suspend fun finishReply(model: String, chatId: Long?, owner: Session) {
        val reply = streaming.value?.text.orEmpty()
        streaming.value = null
        if (reply.isEmpty()) return
        if (chatId != null) {
            repository.addMessage(chatId, "assistant", reply, model = model)
        } else if (session.value.temporary && session.value.temporaryMessages === owner.temporaryMessages) {
            // Only while the user is still in the same temporary chat; otherwise it is gone.
            session.update {
                it.copy(temporaryMessages = it.temporaryMessages + Message(tempIds--, Role.Assistant, reply, model = model))
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    /** Starts a new, empty chat. */
    fun newChat(temporary: Boolean = false) {
        stop()
        session.value = Session(temporary = temporary)
    }

    /** Turns the empty new chat into a temporary chat, or back. */
    fun setTemporary(temporary: Boolean) {
        if (state.value.messages.isNotEmpty()) return
        session.value = Session(temporary = temporary)
    }

    fun openChat(id: Long) {
        stop()
        session.value = Session(chatId = id)
    }

    fun selectModel(name: String) {
        modelName.value = name
    }

    fun renameChat(id: Long, title: String) = viewModelScope.launch { repository.rename(id, title) }
    fun setPinned(id: Long, pinned: Boolean) = viewModelScope.launch { repository.setPinned(id, pinned) }
    fun moveToFolder(id: Long, folderId: Long?) = viewModelScope.launch { repository.moveToFolder(id, folderId) }

    fun deleteChat(id: Long) = viewModelScope.launch {
        if (session.value.chatId == id) newChat()
        repository.deleteChat(id)
    }

    fun createFolder(name: String, thenMoveChat: Long? = null) = viewModelScope.launch {
        val folderId = repository.createFolder(name)
        if (thenMoveChat != null) repository.moveToFolder(thenMoveChat, folderId)
    }

    fun renameFolder(id: Long, name: String) = viewModelScope.launch { repository.renameFolder(id, name) }
    fun deleteFolder(id: Long) = viewModelScope.launch { repository.deleteFolder(id) }

    /** Simulated streaming until the on-device engine arrives in step 3. */
    private suspend fun generateReply(prompt: String, onChunk: (String) -> Unit) {
        delay(900)
        fakeReply(prompt).split(" ").forEachIndexed { i, word ->
            delay(35)
            onChunk(if (i == 0) word else " $word")
        }
    }

    private fun fakeReply(prompt: String) =
        "This is a placeholder reply to \"$prompt\". The on-device model isn't connected yet, " +
            "so these words are generated by the app to test streaming, scrolling and saving. " +
            "Once LiteRT-LM is wired in, Gemma 4 will answer here, using your offline Kiwix library " +
            "for sources."

    private data class ChatParts(
        val session: Session,
        val saved: List<Message>,
        val streaming: Message?,
        val title: String?,
    )

    private fun MessageEntity.toMessage() = Message(
        id = id,
        role = if (role == "user") Role.User else Role.Assistant,
        text = text,
        model = model,
        createdAt = createdAt,
    )

    companion object {
        private const val STREAMING_ID = Long.MIN_VALUE
    }
}
