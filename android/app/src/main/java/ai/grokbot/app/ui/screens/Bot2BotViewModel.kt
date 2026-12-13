package ai.grokbot.app.ui.screens

import ai.grokbot.app.data.CoreRepository
import ai.grokbot.app.data.toUserMessage
import ai.grokbot.app.ui.AppViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import uniffi.grokbot_core.RoundEvents
import uniffi.grokbot_core.RoundInfo

/**
 * Не-Composable ViewModel раннундов бот2бот (T3.4 / T4.5).
 *
 * Слой между [AppViewModel] (единое состояние приложения) и ядром:
 * держит список раннундов активного чата, живой буфер стрима каждого
 * раннунда и ошибки. Реализует [RoundEvents] — колбэки ядра, которые
 * дописывают текст в streamingByRound и обновляют список после
 * onRoundDone / onRoundError.
 *
 * Все suspend-обёртки вызываются из Composable-скоупа
 * (`rememberCoroutineScope().launch`), ошибки ядра превращаются
 * в человекочитаемое сообщение ([toUserMessage]).
 */
class Bot2BotViewModel(private val vm: AppViewModel) : RoundEvents {

    private val scope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val repo: CoreRepository = vm.repoCore()

    private val _rounds: MutableStateFlow<List<RoundInfo>> = MutableStateFlow(emptyList())
    val rounds: StateFlow<List<RoundInfo>> = _rounds

    /** roundId → накопленный текст последнего бота (живой стрим). */
    private val _streamingByRound: MutableStateFlow<Map<String, String>> =
        MutableStateFlow(emptyMap())
    val streamingByRound: StateFlow<Map<String, String>> = _streamingByRound

    private val _error: MutableStateFlow<String?> = MutableStateFlow(null)
    val error: StateFlow<String?> = _error

    init {
        // зеркалируем список раннундов, который ведёт AppViewModel
        scope.launch {
            vm.roundInfos.collect { list -> _rounds.value = list }
        }
    }

    /** Снять корутины (экран закрывается). */
    fun dispose() {
        scope.cancel()
    }

    fun consumeError() {
        _error.value = null
    }

    // ---------- Обёртки над ядром ----------

    /** Создать раннунд: тема, участники (боты), число ходов, колбэки стрима. */
    suspend fun createRound(
        topic: String,
        botIds: List<String>,
        maxSteps: UInt,
        events: RoundEvents,
    ): RoundInfo? {
        val chatId = vm.activeChatId ?: return null
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() || botIds.size < 2) return null
        return try {
            val created = repo.createRound(chatId, cleanTopic, botIds, maxSteps, events)
            refresh(chatId)
            created
        } catch (e: Throwable) {
            _error.value = e.toUserMessage()
            null
        }
    }

    /** Перечитать список раннундов чата из ядра. */
    suspend fun refresh(chatId: String?) {
        try {
            _rounds.value = repo.listRounds(chatId)
            vm.refreshRounds(chatId)
        } catch (e: Throwable) {
            _error.value = e.toUserMessage()
        }
    }

    /** Пауза: текущий ход догенерируется, затем цикл замерзает. */
    suspend fun pause(id: String) {
        try {
            repo.pauseRound(id)
        } catch (e: Throwable) {
            _error.value = e.toUserMessage()
        }
        refresh(vm.activeChatId)
    }

    /** Продолжить после паузы. */
    suspend fun resume(id: String) {
        try {
            repo.resumeRound(id)
        } catch (e: Throwable) {
            _error.value = e.toUserMessage()
        }
        refresh(vm.activeChatId)
    }

    /** Остановить раннунд вручную. */
    suspend fun stop(id: String) {
        try {
            repo.stopRound(id)
        } catch (e: Throwable) {
            _error.value = e.toUserMessage()
        }
        refresh(vm.activeChatId)
    }

    // ---------- RoundEvents ----------

    override fun onRoundDelta(roundId: String, botId: String, text: String) {
        val current = _streamingByRound.value[roundId] ?: ""
        _streamingByRound.value = _streamingByRound.value + (roundId to (current + text))
    }

    override fun onRoundDone(roundId: String) {
        _streamingByRound.value = _streamingByRound.value - roundId
        scope.launch { refresh(vm.activeChatId) }
    }

    override fun onRoundError(roundId: String, message: String) {
        _streamingByRound.value = _streamingByRound.value - roundId
        _error.value = message
        scope.launch { refresh(vm.activeChatId) }
    }
}