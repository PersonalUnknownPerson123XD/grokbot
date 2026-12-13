package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokCard
import ai.grokbot.app.ui.components.MarkdownText
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uniffi.grokbot_core.MessageInfo
import uniffi.grokbot_core.TaskInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: AppViewModel, chatId: String?, onBack: () -> Unit) {
    val chat = vm.chats.value.firstOrNull { it.id == chatId }
    val messages = vm.messages.value
    val streaming = vm.streaming.value
    val busy = vm.busy.value
    val tasks = vm.tasks.value
    val subAgents = vm.agents.value.filter { it.role == "sub" }
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var showDelegate by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(true) }

    LaunchedEffect(chatId) { vm.selectChat(chatId) }
    LaunchedEffect(messages.size, streaming) {
        val count = messages.size + if (streaming != null) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            chat?.title?.ifBlank { "Чат" } ?: "Чат",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        chat?.let { c ->
                            val agent = vm.agents.value.firstOrNull { it.id == c.agentId }
                            Text(
                                "${agent?.name ?: "?"} · ${agent?.model?.model ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    TextButton(onClick = { showTasks = !showTasks }) {
                        Text(if (showTasks) "скрыть задачи" else "задачи")
                    }
                    chat?.let {
                        TextButton(onClick = { vm.deleteChat(it.id); onBack() }) { Text("удалить") }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Спросите что угодно…") },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    if (busy) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator(modifier = Modifier.size(22.dp)) }
                    } else {
                        FilledIconButton(
                            onClick = {
                                val text = input.trim()
                                if (text.isNotEmpty()) {
                                    vm.sendToActiveChat(text)
                                    input = ""
                                }
                            },
                            enabled = chat != null && input.isNotBlank(),
                        ) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Отправить")
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (showTasks) {
                TasksPanel(
                    tasks = tasks,
                    subAgents = subAgents,
                    onDelegate = { showDelegate = true },
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(messages, key = { it.id }) { m ->
                    MessageBubble(m)
                }
                if (streaming != null) {
                    item {
                        MarkdownText(streaming + "\n\n▍")
                    }
                }
            }
        }
    }

    if (showDelegate) {
        DelegateDialog(
            subAgents = subAgents,
            onDismiss = { showDelegate = false },
            onDelegate = { agentId, prompt ->
                vm.delegateTask(agentId, prompt)
                showDelegate = false
            },
        )
    }
}

@Composable
private fun MessageBubble(m: MessageInfo) {
    val isUser = m.role == "user"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        if (isUser) {
            Box(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(
                            topStart = 20.dp,
                            topEnd = 20.dp,
                            bottomStart = 20.dp,
                            bottomEnd = 6.dp,
                        ),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(m.content, style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Grok",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                VSpace(4)
                MarkdownText(m.content)
            }
        }
    }
}

@Composable
private fun TasksPanel(
    tasks: List<TaskInfo>,
    subAgents: List<uniffi.grokbot_core.AgentInfo>,
    onDelegate: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Сабагенты (${tasks.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (subAgents.isNotEmpty()) {
                    TextButton(onClick = onDelegate, enabled = subAgents.isNotEmpty()) {
                        Text("+ задача")
                    }
                }
            }
            if (tasks.isNotEmpty()) {
                LazyColumn(modifier = Modifier.height(160.dp)) {
                    items(tasks, key = { it.id }) { t ->
                        val agent = subAgents.firstOrNull { it.id == t.agentId }
                        GrokCard(modifier = Modifier.padding(vertical = 4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    agent?.name ?: "субагент",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                StatusChip(t.status)
                            }
                            VSpace(4)
                            Text(
                                t.prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                            )
                            if (t.result.isNotBlank()) {
                                VSpace(4)
                                Text(
                                    t.result,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(12.dp),
                                        )
                                        .padding(8.dp),
                                )
                            }
                            if (t.error != null) {
                                VSpace(4)
                                Text(
                                    "Ошибка: ${t.error}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(status: String) {
    val color = when (status) {
        "done" -> MaterialTheme.colorScheme.tertiary
        "failed" -> MaterialTheme.colorScheme.error
        "running" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AssistChip(
        onClick = {},
        label = { Text(status, style = MaterialTheme.typography.labelSmall) },
        colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
            labelColor = color,
        ),
    )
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                    ) {
                        androidx.compose.material3.FilterChip(
                            selected = a.id == agentId,
                            onClick = { agentId = a.id },
                            label = { Text("${a.name} · ${a.model.model}") },
                        )
                    }
                }
                VSpace(8)
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Промпт задачи") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onDelegate(agentId, prompt.trim()) }, enabled = prompt.isNotBlank()) {
                Text("Запустить")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}