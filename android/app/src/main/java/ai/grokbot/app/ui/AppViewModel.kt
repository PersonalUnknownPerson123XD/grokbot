package ai.grokbot.app.ui

import ai.grokbot.app.data.CoreRepository
import ai.grokbot.app.data.toUserMessage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import uniffi.grokbot_core.AgentInfo
import uniffi.grokbot_core.ChatInfo
import uniffi.grokbot_core.EndpointInfo
import uniffi.grokbot_core.MessageInfo
import uniffi.grokbot_core.StreamListener
import uniffi.grokbot_core.TaskEvents
import uniffi.grokbot_core.TaskInfo

/** Единое состояние приложения. */
class AppViewModel(private val repo: CoreRepository) : ViewModel() {

    val endpoints: StateFlow<List<EndpointInfo>> = MutableStateFlow(emptyList())
    val agents: StateFlow<List<AgentInfo>> = MutableStateFlow(emptyList())
    val chats: StateFlow<List<ChatInfo>> = MutableStateFlow(emptyList())
    val tasks: StateFlow<List<TaskInfo>> = MutableStateFlow(emptyList())
    val messages: StateFlow<List<MessageInfo>> = MutableStateFlow(emptyList())
    val streaming: StateFlow<String?> = MutableStateFlow(null)
    val busy: StateFlow<Boolean> = MutableStateFlow(false)
    val error: StateFlow<String?> = MutableStateFlow(null)

    var activeChatId by mutableStateOf<String?>(null)
        private set

    /** Доступ к репозиторию ядра для экранов, которым нужны suspend-методы. */
    fun repoCore(): CoreRepository = repo

    companion object {
        fun factory(repo: CoreRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AppViewModel(repo) as T
            }
    }

    init {
        refreshAll()
    }

    fun refreshAll() {
        viewModelScope.launch {
            safe {
                (endpoints as MutableStateFlow).value = repo.endpoints()
                (agents as MutableStateFlow).value =
                    repo.agents("main") + repo.agents("sub")
                (chats as MutableStateFlow).value = repo.chats()
                refreshTasks()
            }
        }
    }

    fun refreshTasks() {
        viewModelScope.launch {
            safe { (tasks as MutableStateFlow).value = repo.tasks(activeChatId) }
        }
    }

    fun consumeError() {
        (error as MutableStateFlow).value = null
    }

    private fun showError(e: Throwable) {
        (error as MutableStateFlow).value = e.toUserMessage()
    }

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            showError(e)
        }
    }

    private suspend inline fun <T> runSafe(crossinline block: suspend () -> T): T? =
        try {
            block()
        } catch (e: Throwable) {
            showError(e)
            null
        }

    // ---------- Эндпойнты ----------

    fun addEndpoint(name: String, baseUrl: String, apiKey: String, searchUrl: String) {
        viewModelScope.launch {
            runSafe { repo.addEndpoint(name, baseUrl, apiKey, searchUrl) }
            refreshAll()
        }
    }

    fun updateEndpoint(
        id: String, name: String, baseUrl: String, apiKey: String,
        searchUrl: String, enabled: Boolean,
    ) {
        viewModelScope.launch {
            runSafe {
                repo.updateEndpoint(id, name, baseUrl, apiKey, searchUrl, enabled)
            }
            refreshAll()
        }
    }

    fun deleteEndpoint(id: String) {
        viewModelScope.launch {
            runSafe { repo.deleteEndpoint(id) }
            refreshAll()
        }
    }

    fun fetchModels(endpointId: String, onResult: (List<String>) -> Unit) {
        viewModelScope.launch {
            val list = runSafe { repo.models(endpointId) } ?: emptyList()
            onResult(list)
        }
    }

    fun setModels(endpointId: String, models: List<String>) {
        viewModelScope.launch {
            runSafe { repo.setModels(endpointId, models) }
            refreshAll()
        }
    }

    // ---------- Агенты ----------

    fun addAgent(
        name: String, prompt: String, endpointId: String, model: String,
        temperature: Float, role: String, webSearch: Boolean,
    ) {
        viewModelScope.launch {
            runSafe {
                repo.addAgent(name, prompt, endpointId, model, temperature, role, webSearch)
            }
            refreshAll()
        }
    }

    fun updateAgent(
        id: String, name: String, prompt: String, endpointId: String, model: String,
        temperature: Float, role: String, webSearch: Boolean,
    ) {
        viewModelScope.launch {
            runSafe {
                repo.updateAgent(id, name, prompt, endpointId, model, temperature, role, webSearch)
            }
            refreshAll()
        }
    }

    fun deleteAgent(id: String) {
        viewModelScope.launch {
            runSafe { repo.deleteAgent(id) }
            refreshAll()
        }
    }

    // ---------- Чаты ----------

    fun createChat(title: String, agentId: String) {
        viewModelScope.launch {
            val chat = runSafe { repo.createChat(title, agentId) }
            if (chat != null) {
                (chats as MutableStateFlow).value = repo.chats()
                selectChat(chat.id)
            }
        }
    }

    fun selectChat(chatId: String?) {
        activeChatId = chatId
        viewModelScope.launch {
            safe {
                val chat = repo.chats().firstOrNull { it.id == chatId }
                (messages as MutableStateFlow).value = chat?.messages ?: emptyList()
            }
            refreshTasks()
        }
    }

    fun deleteChat(id: String) {
        viewModelScope.launch {
            runSafe { repo.deleteChat(id) }
            if (activeChatId == id) {
                activeChatId = null
                (messages as MutableStateFlow).value = emptyList()
            }
            refreshAll()
        }
    }

    // ---------- Сообщения ----------

    fun sendToActiveChat(text: String) {
        val chatId = activeChatId ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            val listener = object : StreamListener {
                override fun onDelta(text: String) {
                    synchronized(this@AppViewModel) {
                        val cur = (streaming as MutableStateFlow).value ?: ""
                        (streaming as MutableStateFlow).value = cur + text
                    }
                }

                override fun onDone() {
                    (streaming as MutableStateFlow).value = null
                    (busy as MutableStateFlow).value = false
                }

                override fun onError(message: String) {
                    (streaming as MutableStateFlow).value = null
                    (busy as MutableStateFlow).value = false
                    (error as MutableStateFlow).value = message
                }
            }
            (busy as MutableStateFlow).value = true
            // локально показываем сообщение пользователя сразу
            val optimistic = MessageInfo(
                id = "local-${System.currentTimeMillis()}",
                role = "user",
                content = text,
                agentId = null,
                createdAt = "",
            )
            (messages as MutableStateFlow).value =
                (messages.value + optimistic)
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runSafe { repo.sendMessage(chatId, text, listener) }
            }
            // после завершения подтягиваем сохранённое состояние чата
            runSafe {
                val chat = repo.chats().firstOrNull { it.id == chatId }
                (messages as MutableStateFlow).value = chat?.messages
                    ?: (messages.value.filter { it.id != optimistic.id })
            }
            (busy as MutableStateFlow).value = false
            result != null
        }
    }

    // ---------- Сабагенты ----------

    fun delegateTask(agentId: String, prompt: String) {
        val chatId = activeChatId ?: return
        if (prompt.isBlank()) return
        viewModelScope.launch {
            val events = object : TaskEvents {
                override fun onTaskDelta(taskId: String, text: String) {
                    updateTask(taskId) { it.copy(result = (it.result + text)) }
                }

                override fun onTaskDone(taskId: String) {
                    updateTask(taskId) { it.copy(status = "done") }
                }

                override fun onTaskError(taskId: String, message: String) {
                    updateTask(taskId) { it.copy(status = "failed", error = message) }
                }
            }
            runSafe { repo.createTask(chatId, agentId, prompt, events) }
            refreshTasks()
        }
    }

    private fun updateTask(taskId: String, transform: (TaskInfo) -> TaskInfo) {
        (tasks as MutableStateFlow).value = tasks.value.map {
            if (it.id == taskId) transform(it) else it
        }
    }

    // ---------- Экспорт ----------

    fun exportState(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val json = runSafe { repo.exportState() } ?: "{}"
            onResult(json)
        }
    }

    // ---------- Бот2бот ----------
    val roundInfos: MutableStateFlow<List<uniffi.grokbot_core.RoundInfo>> = MutableStateFlow(emptyList())
    fun refreshRounds(chatId: String? = activeChatId) {
        viewModelScope.launch {
            try { roundInfos.value = repo.listRounds(chatId) } catch (_: Throwable) {}
        }
    }
    fun createRound(topic: String, botIds: List<String>, maxSteps: UInt, events: uniffi.grokbot_core.RoundEvents) {
        val chatId = activeChatId ?: return
        viewModelScope.launch {
            try {
                repo.createRound(chatId, topic, botIds, maxSteps, events)
                refreshRounds()
            } catch (e: Throwable) { (error as MutableStateFlow).value = e.toUserMessage() }
        }
    }
    fun pauseRound(id: String) { viewModelScope.launch { try { repo.pauseRound(id); refreshRounds() } catch (_: Throwable) {} } }
    fun resumeRound(id: String) { viewModelScope.launch { try { repo.resumeRound(id); refreshRounds() } catch (_: Throwable) {} } }
    fun stopRound(id: String) { viewModelScope.launch { try { repo.stopRound(id); refreshRounds() } catch (_: Throwable) {} } }
}