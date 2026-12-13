package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokInputBar
import ai.grokbot.app.ui.components.GrokTopBar
import ai.grokbot.app.ui.components.MarkdownText
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import uniffi.grokbot_core.MessageInfo
import uniffi.grokbot_core.TaskInfo

/**
 * Экран «Ask» — главный чат, дизайн 1:1 как в Grok:
 * правые скруглённые пузыри пользователя, ответ модели текстом слева,
 * нижний инпут-пил (GrokInputBar), панель задач сабагентов сверху.
 */
@Composable
fun AskScreen(
    vm: AppViewModel,
    tabIndex: Int,
    onTab: (Int) -> Unit,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
) {
    val messages = vm.messages.value
    val streaming = vm.streaming.value
    val busy = vm.busy.value
    val tasks = vm.tasks.value
    val agents = vm.agents.value
    val chat = vm.chats.value.firstOrNull { it.id == vm.activeChatId }
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<MessageInfo?>(null) }
    var showTasks by remember { mutableStateOf(true) }
    var showModelMenu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(vm.activeChatId) { vm.selectChat(vm.activeChatId) }
    LaunchedEffect(messages.size, streaming) {
        val count = messages.size + if (streaming != null) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GrokTopBar(
            tabs = listOf("Ask", "Imagine", "Build"),
            selected = tabIndex,
            onSelect = onTab,
            onMenu = onMenu,
            actionIcon = {
                androidx.compose.material3.IconButton(onClick = onNewChat) {
                    Icon(Icons.Filled.Edit, contentDescription = "Новый чат")
                }
            },
        )

        // Панель сабагентов (задачи)
        if (showTasks && tasks.isNotEmpty()) {
            SurfaceTasks(
                tasks = tasks,
                agents = agents,
                onClose = { showTasks = false },
                onDelegate = { agentId, prompt -> vm.delegateTask(agentId, prompt) },
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty() && streaming == null) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "Ask anything...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.headlineLarge,
                            )
                        }
                    }
                }
                items(messages, key = { it.id }) { m ->
                    MessageRow(
                        m = m,
                        onLongPress = { actionsFor = m },
                    )
                }
                if (streaming != null) {
                    item {
                        Row {
                            Icon(
                                Icons.Filled.SmartToy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            MarkdownText(streaming + "\n\n▍")
                        }
                    }
                }
            }
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(8.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        // Модель активного чата (чип под инпутом-строкой)
        if (chat != null) {
            val agent = agents.firstOrNull { it.id == chat.agentId }
            Row(
                modifier = Modifier.padding(start = 20.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = agent?.let { "${it.name} · ${it.model.model}" } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.combinedClickable(
                        onClick = { showModelMenu = true },
                        onLongClick = { showModelMenu = true },
                    ),
                )
                DropdownMenu(
                    expanded = showModelMenu,
                    onDismissRequest = { showModelMenu = false },
                ) {
                    agents.filter { it.role == "main" }.forEach { a ->
                        DropdownMenuItem(
                            text = { Text("${a.name} · ${a.model.model}") },
                            onClick = {
                                // переключение агента чата — черновик: создаём новый чат
                                showModelMenu = false
                            },
                        )
                    }
                }
            }
        }

        GrokInputBar(
            value = input,
            onValueChange = { input = it },
            onSend = {
                val text = input.trim()
                if (text.isNotEmpty()) {
                    vm.sendToActiveChat(text)
                    input = ""
                }
            },
            onAttach = { /* вложения — T4.2 */ },
            onSpeak = { /* голосовой режим — T4.8 */ },
            onAutoClick = { showModelMenu = true },
            enabled = chat != null,
        )
    }

    actionsFor?.let { m ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { actionsFor = null },
            title = { Text("Сообщение") },
            text = { Text(m.content.take(300)) },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(m.content))
                    actionsFor = null
                }) { Text("Копировать") }
            },
            dismissButton = {
                TextButton(onClick = { actionsFor = null }) { Text("Закрыть") }
            },
        )
    }
}

@Composable
private fun MessageRow(m: MessageInfo, onLongPress: () -> Unit) {
    val isUser = m.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        if (isUser) {
            Box(
                modifier = Modifier
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                    )
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onLongPress,
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(m.content, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Column(modifier = Modifier
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Grok",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VSpace(4)
                MarkdownText(m.content)
            }
        }
    }
}

/** Панель выполняющихся задач субагентов (лента статусов + делегирование). */
@Composable
private fun SurfaceTasks(
    tasks: List<TaskInfo>,
    agents: List<uniffi.grokbot_core.AgentInfo>,
    onClose: () -> Unit,
    onDelegate: (String, String) -> Unit,
) {
    val subs = agents.filter { it.role == "sub" }
    var showDelegate by remember { mutableStateOf(false) }

    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.padding(horizontal = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Cубагенты (${tasks.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    if (subs.isNotEmpty()) {
                        TextButton(onClick = { showDelegate = true }) { Text("+ задача") }
                    }
                    TextButton(onClick = onClose) { Text("×") }
                }
            }
            tasks.take(4).forEach { t ->
                val agent = subs.firstOrNull { it.id == t.agentId }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        "• ${agent?.name ?: "sub"}: ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        when (t.status) {
                            "running" -> "выполняет: ${t.prompt.take(40)}"
                            "done" -> "готово: ${t.result.take(60)}"
                            "failed" -> "ошибка: ${t.error ?: "?"}"
                            else -> "в очереди: ${t.prompt.take(40)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    if (showDelegate) {
        DelegateDialog(
            subAgents = subs,
            onDismiss = { showDelegate = false },
            onDelegate = onDelegate,
        )
    }
}

@Composable
private fun DelegateDialog(
    subAgents: List<uniffi.grokbot_core.AgentInfo>,
    onDismiss: () -> Unit,
    onDelegate: (String, String) -> Unit,
) {
    var agentId by remember { mutableStateOf(subAgents.firstOrNull()?.id ?: "") }
    var prompt by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Задача субагенту") },
        text = {
            Column {
                subAgents.forEach { a ->
                    Row(modifier = Modifier.padding(vertical = 2.dp)) {
                        androidx.compose.material3.FilterChip(
                            selected = a.id == agentId,
                            onClick = { agentId = a.id },
                            label = { Text("${a.name} · ${a.model.model}") },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Промпт задачи") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onDelegate(agentId, prompt.trim()) },
                enabled = prompt.isNotBlank(),
            ) { Text("Запустить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private val Color = Color(0xFF8B7CF6)