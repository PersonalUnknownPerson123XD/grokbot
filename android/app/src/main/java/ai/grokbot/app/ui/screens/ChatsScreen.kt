package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokCard
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uniffi.grokbot_core.ChatInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(vm: AppViewModel, onOpenChat: (String) -> Unit) {
    val chats = vm.chats.value
    val agents = vm.agents.value.filter { it.role == "main" }
    var showNew by remember { mutableStateOf(false) }
    val active = vm.activeChatId

    Scaffold(
        topBar = { TopAppBar(title = { Text("GrokBot") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { showNew = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Новый чат")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (chats.isEmpty()) {
                item {
                    Text(
                        "Нет чатов. Нажмите + чтобы начать.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(chats, key = { it.id }) { chat ->
                val agent = agents.firstOrNull { it.id == chat.agentId }
                GrokCard(modifier = Modifier.clickable {
                    vm.selectChat(chat.id)
                    onOpenChat(chat.id)
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                chat.title.ifBlank { "Без названия" },
                                style = MaterialTheme.typography.titleLarge,
                            )
                            VSpace(2)
                            Text(
                                "${agent?.name ?: "?"} · ${agent?.model?.model ?: "—"}" +
                                    " · ${chat.messages.size} сообщ.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val last = chat.messages.lastOrNull()
                            if (last != null) {
                                VSpace(6)
                                Text(
                                    last.content.take(80),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (chat.id == active) {
                            Text(
                                "●",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        IconButton(onClick = { vm.deleteChat(chat.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить")
                        }
                    }
                }
            }
        }
    }

    if (showNew) {
        NewChatDialog(
            agents = agents,
            onDismiss = { showNew = false },
            onCreate = { title, agentId ->
                vm.createChat(title, agentId)
                showNew = false
            },
        )
    }
}

@Composable
private fun NewChatDialog(
    agents: List<uniffi.grokbot_core.AgentInfo>,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var agentId by remember { mutableStateOf(agents.firstOrNull()?.id ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый чат") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                if (agents.isEmpty()) {
                    Text(
                        "Сначала создайте главного агента на вкладке «Агенты»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text("Агент", style = MaterialTheme.typography.labelSmall)
                    VSpace(4)
                    agents.forEach { a ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = a.id == agentId,
                                onClick = { agentId = a.id },
                                label = { Text("${a.name} · ${a.model.model}") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title.trim().ifBlank { "Чат" }, agentId) },
                enabled = agentId.isNotBlank(),
            ) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}