package ai.grokbot.app.data

import uniffi.grokbot_core.Core
import uniffi.grokbot_core.CoreException
import uniffi.grokbot_core.StreamListener
import uniffi.grokbot_core.TaskEvents

/** Ошибки ядра в виде простого сообщения для UI. */
fun Throwable.toUserMessage(): String = when (this) {
    is CoreException.Http -> "Сеть: ${this.v1}"
    is CoreException.Api -> "API: ${this.v1}"
    is CoreException.NotFound -> "Не найдено: ${this.v1}"
    is CoreException.Io -> "ФС: ${this.v1}"
    is CoreException.Json -> "Данные: ${this.v1}"
    else -> this.message ?: this::class.simpleName ?: "Ошибка"
}

/** Тонкая обёртка над UniFFI-ядром. */
class CoreRepository(val core: Core) {

    // --- Эндпойнты ---
    suspend fun endpoints() = core.listEndpoints()

    suspend fun addEndpoint(name: String, baseUrl: String, apiKey: String, searchUrl: String) =
        core.addEndpoint(name, baseUrl, apiKey, searchUrl)

    suspend fun updateEndpoint(
        id: String, name: String, baseUrl: String, apiKey: String,
        searchUrl: String, enabled: Boolean,
    ) = core.updateEndpoint(id, name, baseUrl, apiKey, searchUrl, enabled)

    suspend fun deleteEndpoint(id: String) = core.deleteEndpoint(id)

    suspend fun models(endpointId: String) = core.listModels(endpointId)

    suspend fun setModels(endpointId: String, models: List<String>) =
        core.setModels(endpointId, models)

    // --- Агенты ---
    suspend fun agents(role: String) = core.listAgents(role)

    suspend fun addAgent(
        name: String, prompt: String, endpointId: String, model: String,
        temperature: Float, role: String, webSearch: Boolean,
    ) = core.addAgent(name, prompt, endpointId, model, temperature, role, webSearch)

    suspend fun updateAgent(
        id: String, name: String, prompt: String, endpointId: String, model: String,
        temperature: Float, role: String, webSearch: Boolean,
    ) = core.updateAgent(id, name, prompt, endpointId, model, temperature, role, webSearch)

    suspend fun deleteAgent(id: String) = core.deleteAgent(id)

    // --- Чаты ---
    suspend fun chats() = core.listChats()

    suspend fun createChat(title: String, agentId: String) = core.createChat(title, agentId)

    suspend fun deleteChat(id: String) = core.deleteChat(id)

    // --- Сообщения / задачи ---
    suspend fun sendMessage(
        chatId: String, text: String,
        listener: uniffi.grokbot_core.StreamListener,
    ) = core.sendMessage(chatId, text, listener)

    suspend fun createTask(chatId: String, agentId: String, prompt: String, events: TaskEvents) =
        core.createTask(chatId, agentId, prompt, events)

    suspend fun tasks(chatId: String?) = core.listTasks(chatId)

    suspend fun webSearch(endpointId: String, query: String) =
        core.webSearch(endpointId, query)

    suspend fun exportState(): String = core.stateJson()

    // --- Компьютер-агент (CDP / VNC / SSH) ---
    suspend fun computerConnect(url: String) = core.computerConnect(url)

    suspend fun computerNavigate(url: String) = core.computerNavigate(url)

    suspend fun computerScreenshot() = core.computerScreenshot()

    suspend fun computerClick(x: Double, y: Double) = core.computerClick(x, y)

    suspend fun computerType(text: String) = core.computerType(text)

    suspend fun computerVncHello(url: String) = core.computerVncHello(url)

    suspend fun computerSshProbe(url: String) = core.computerSshProbe(url)

    // --- Раннунды бот2бот ---
    suspend fun listRounds(chatId: String?) = core.listRounds(chatId)

    suspend fun createRound(
        chatId: String,
        topic: String,
        botIds: List<String>,
        maxSteps: UInt,
        events: uniffi.grokbot_core.RoundEvents,
    ) = core.createRound(chatId, topic, botIds, maxSteps, events)

    suspend fun pauseRound(id: String) = core.pauseRound(id)

    suspend fun resumeRound(id: String) = core.resumeRound(id)

    suspend fun stopRound(id: String) = core.stopRound(id)
}