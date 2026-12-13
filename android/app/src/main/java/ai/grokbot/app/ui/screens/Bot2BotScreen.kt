package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.MarkdownText
import ai.grokbot.app.ui.components.SectionHeader
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import uniffi.grokbot_core.AgentInfo
import uniffi.grokbot_core.RoundEvents
import uniffi.grokbot_core.RoundInfo
import uniffi.grokbot_core.RoundMessageInfo

private const val MIN_STEPS = 2f
private const val MAX_STEPS = 20f

/**
 * Экран раннунда бот2бот (T4.5): форма создания (тема, боты, число ходов),
 * лента реплик с живым стримом, статус-чип и управление
 * (пауза / продолжить / стоп), список всех раннундов чата.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Bot2BotScreen(vm: AppViewModel, onBack: () -> Unit) {
    val b2b = remember { Bot2BotViewModel(vm) }
    DisposableEffect(Unit) { onDispose { b2b.dispose() } }

    val rounds by b2b.rounds.collectAsState()
    val streamingMap by b2b.streamingByRound.collectAsState()
    val agents = vm.agents.value.filter { it.role == "sub" }
    val chatId = vm.activeChatId
    val scope = rememberCoroutineScope()

    // локальный стрим-буфер: roundId → накопленный текст последнего бота
    val streamBuffer = remember { mutableStateMapOf<String, String>() }
    val listState = rememberLazyListState()

    val events = remember(b2b) {
        object : RoundEvents {
            override fun onRoundDelta(roundId: String, botId: String, text: String) {
                streamBuffer[roundId] = (streamBuffer[roundId] ?: "") + text
                b2b.onRoundDelta(roundId, botId, text)
            }

            override fun onRoundDone(roundId: String) {
                streamBuffer.remove(roundId)
                b2b.onRoundDone(roundId)
            }

            override fun onRoundError(roundId: String, message: String) {
                streamBuffer.remove(roundId)
                b2b.onRoundError(roundId, message)
            }
        }
    }

    LaunchedEffect(chatId) { b2b.refresh(chatId) }
    val errorMessage by b2b.error.collectAsState()

    val activeRoundId = remember { mutableStateOf<String?>(null) }
    val displayRound: RoundInfo? = rounds.firstOrNull { it.id == activeRoundId.value }
        ?: rounds.firstOrNull { it.status == "running" || it.status == "paused" }
        ?: rounds.firstOrNull()

    var topic by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf(MIN_STEPS) }
    val selected = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(displayRound?.id, streamBuffer.size, errorMessage) {
        val count = displayRound?.messages?.size ?: 0
        if (count > 0) {
            // форма создания (1) + возможная плашка ошибки (1) идут первыми
            val prefix = if (errorMessage != null) 2 else 1
            listState.animateScrollToItem(prefix + count - 1)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Бот2бот", style = MaterialTheme.typography.titleLarge)
                        Text(
                            displayRound?.let { "Шаг ${it.messages.size} / ${it.maxSteps}" }
                                ?: "Новый раннунд",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                actions = {
                    displayRound?.let { r -> RoundStatusChip(r.status) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- форма создания ---
            item {
                RoundFormCard(
                    topic = topic,
                    onTopic = { topic = it },
                    steps = steps,
                    onSteps = { steps = it },
                    agents = agents,
                    selected = selected,
                    onToggle = { id, isOn ->
                        if (isOn) selected[id] = true else selected.remove(id)
                    },
                    canStart = topic.isNotBlank() &&
                        selected.count { it.value } >= 2,
                    onStart = {
                        scope.launch {
                            val ids = selected.filter { it.value }.keys.toList()
                            b2b.createRound(
                                topic = topic,
                                botIds = ids,
                                maxSteps = steps.roundToInt().toUInt(),
                                events = events,
                            )
                            streamBuffer.clear()
                            selected.clear()
                            topic = ""
                        }
                    },
                )
            }

            if (errorMessage != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.errorContainer,
                                RoundedCornerShape(16.dp),
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { b2b.consumeError() }) { Text("Ок") }
                    }
                }
            }

            // --- лента активного раннунда ---
            displayRound?.let { active ->
                if (active.messages.isNotEmpty()) {
                    item {
                        Text(
                            "«${active.topic}»",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    items(active.messages, key = { it.id }) { m ->
                        RoundMessageRow(m)
                    }
                }
                // живой стрим: читаем буфер внутри item, чтобы на каждую дельту
// перерисовывалась только эта строка, а не вся лента
                item {
                    val live = streamBuffer[active.id]
                    if (live != null && live.isNotEmpty()) {
                        StreamingRow(text = live + "▍")
                    }
                }

                // --- управление раннундом ---
                item {
                    RoundControls(
                        round = active,
                        onPause = { scope.launch { b2b.pause(active.id) } },
                        onResume = { scope.launch { b2b.resume(active.id) } },
                        onStop = { scope.launch { b2b.stop(active.id) } },
                    )
                }
            }

            // --- список всех раннундов чата ---
            if (rounds.isNotEmpty()) {
                item { SectionHeader("Раннунды (${rounds.size})") }
                items(rounds, key = { it.id }) { r ->
                    RoundListRow(
                        round = r,
                        active = r.id == displayRound?.id,
                        streaming = streamingMap[r.id] != null,
                        onClick = { activeRoundId.value = r.id },
                    )
                }
            }
        }
    }
}

/** Статус-чип раннунда: idle / running / paused / done / failed. */
@Composable
private fun RoundStatusChip(status: String) {
    val color = when (status) {
        "running" -> MaterialTheme.colorScheme.primary
        "paused" -> MaterialTheme.colorScheme.tertiary
        "failed" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.2f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            when (status) {
                "running" -> "идёт"
                "paused" -> "пауза"
                "done" -> "готово"
                "failed" -> "ошибка"
                else -> "ожидание"
            },
            color = color,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Карточка создания раннунда: тема, боты, число ходов, «Запустить». */
@Composable
private fun RoundFormCard(
    topic: String,
    onTopic: (String) -> Unit,
    steps: Float,
    onSteps: (Float) -> Unit,
    agents: List<AgentInfo>,
    selected: Map<String, Boolean>,
    onToggle: (String, Boolean) -> Unit,
    canStart: Boolean,
    onStart: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Text("Новый раннунд", style = MaterialTheme.typography.titleMedium)
        VSpace(10)
        OutlinedTextField(
            value = topic,
            onValueChange = onTopic,
            label = { Text("Тема обсуждения") },
            singleLine = false,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(10)
        Text("Участники (ботов 2+)", style = MaterialTheme.typography.labelLarge)
        VSpace(6)
        if (agents.isEmpty()) {
            Text(
                "Нет ботов роли «sub» — создайте их на экране «Боты».",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                agents.forEach { a ->
                    FilterChip(
                        selected = selected[a.id] == true,
                        onClick = { onToggle(a.id, selected[a.id] != true) },
                        label = { Text(a.name) },
                    )
                }
            }
        }
        VSpace(10)
        Text(
            "Число ходов: ${steps.roundToInt().toUInt()}",
            style = MaterialTheme.typography.labelLarge,
        )
        Slider(
            value = steps,
            onValueChange = onSteps,
            valueRange = MIN_STEPS..MAX_STEPS,
        )
        VSpace(6)
        Button(
            onClick = onStart,
            enabled = canStart,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Запустить") }
    }
}

/** Реплика бота: аватар слева, имя, markdown-содержимое. */
@Composable
private fun RoundMessageRow(m: RoundMessageInfo) {
    Row(modifier = Modifier.fillMaxWidth()) {
        AgentAvatar(m.botName, "sub", size = 40)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    m.botName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                )
                if (m.step > 0u) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "ход ${m.step}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            VSpace(4)
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(18.dp),
                    )
                    .padding(12.dp),
            ) {
                MarkdownText(m.content)
            }
        }
    }
}

/** Живой стрим: мигающий курсор после накопленного текста. */
@Composable
private fun StreamingRow(text: String) {
    val alpha by rememberInfiniteTransition(label = "cursor").animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "cursorAlpha",
    )
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(18.dp),
                )
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                MarkdownText(text.dropLast(1), modifier = Modifier.weight(1f))
                Text(
                    "▍",
                    color = MaterialTheme.colorScheme.primary.copy(alpha = alpha),
                    fontSize = 15.sp,
                )
            }
        }
    }
}

/** Кнопки управления раннундом: Пауза / Продолжить / Стоп. */
@Composable
private fun RoundControls(
    round: RoundInfo,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    val live = round.status == "running" || round.status == "paused"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
            .padding(12.dp),
    ) {
        Text(
            round.topic,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
        )
        VSpace(8)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (round.status == "running") {
                Button(onClick = onPause) {
                    Icon(
                        Icons.Filled.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Пауза")
                }
            }
            if (round.status == "paused") {
                Button(onClick = onResume) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Продолжить")
                }
            }
            if (live) {
                TextButton(onClick = onStop) {
                    Icon(
                        Icons.Filled.Stop,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Стоп")
                }
            }
            if (!live) {
                Text(
                    when (round.status) {
                        "done" -> "Раннунд завершён"
                        "failed" -> "Раннунд с ошибкой: ${round.stopReason ?: "?"}"
                        else -> "Раннунд не запущен"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        round.stopReason?.let { reason ->
            VSpace(4)
            Text(
                reason,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Строка списка раннундов чата. */
@Composable
private fun RoundListRow(
    round: RoundInfo,
    active: Boolean,
    streaming: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (active) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
                RoundedCornerShape(16.dp),
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                round.topic.ifBlank { "Без темы" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
            )
            Text(
                "участников: ${round.participants.size} · ходов: ${round.messages.size}/${round.maxSteps}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (streaming) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "стрим",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        RoundStatusChip(round.status)
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onClick) { Text("Открыть") }
    }
}