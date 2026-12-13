package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokCard
import ai.grokbot.app.ui.components.LabeledText
import ai.grokbot.app.ui.components.SectionHeader
import ai.grokbot.app.ui.components.VSpace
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import uniffi.grokbot_core.AgentInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen(vm: AppViewModel) {
    val agents = vm.agents.value
    var editing by remember { mutableStateOf<AgentInfo?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Агенты") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editing = null
                showDialog = true
            }) { Icon(Icons.Filled.Add, contentDescription = "Добавить") }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionHeader("Главные агенты") }
            items(agents.filter { it.role == "main" }, key = { it.id }) { a ->
                AgentCard(a, vm, onEdit = {
                    editing = a
                    showDialog = true
                })
            }
            item { SectionHeader("Субагенты") }
            items(agents.filter { it.role == "sub" }, key = { it.id }) { a ->
                AgentCard(a, vm, onEdit = {
                    editing = a
                    showDialog = true
                })
            }
        }
    }

    if (showDialog) {
        AgentDialog(
            initial = editing,
            vm = vm,
            onDismiss = { showDialog = false },
            onSave = { name, prompt, endpointId, model, temp, role, web ->
                if (editing == null) {
                    vm.addAgent(name, prompt, endpointId, model, temp, role, web)
                } else {
                    vm.updateAgent(editing!!.id, name, prompt, endpointId, model, temp, role, web)
                }
                showDialog = false
            },
        )
    }
}

@Composable
private fun AgentCard(a: AgentInfo, vm: AppViewModel, onEdit: () -> Unit) {
    GrokCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.name, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    if (a.role == "sub") {
                        AssistChip(
                            onClick = {},
                            label = { Text("суб", style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                VSpace(2)
                Text(
                    a.systemPrompt.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            IconButton(onClick = { vm.deleteAgent(a.id) }) {
                Icon(Icons.Filled.Delete, contentDescription = "Удалить")
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Изменить")
            }
        }
        VSpace(8)
        LabeledText("Модель", a.model.model)
        VSpace(2)
        LabeledText("Темп.", "%.2f".format(a.temperature))
        VSpace(2)
        LabeledText("Веб-поиск", if (a.useWebSearch) "вкл" else "выкл")
    }
}

@Composable
private fun AgentDialog(
    initial: AgentInfo?,
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Float, String, Boolean) -> Unit,
) {
    val endpoints = vm.endpoints.value
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var prompt by remember { mutableStateOf(initial?.systemPrompt ?: "") }
    var role by remember { mutableStateOf(initial?.role ?: "main") }
    var endpointId by remember {
        mutableStateOf(initial?.model?.endpointId ?: endpoints.firstOrNull()?.id ?: "")
    }
    var model by remember { mutableStateOf(initial?.model?.model ?: "") }
    var temp by remember { mutableStateOf(initial?.temperature ?: 0.7f) }
    var web by remember { mutableStateOf(initial?.useWebSearch ?: false) }

    val ep = endpoints.firstOrNull { it.id == endpointId }
    val models = ep?.models ?: emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новый агент" else "Изменить агента") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = role == "main",
                        onClick = { role = "main" },
                        label = { Text("Главный") },
                    )
                    FilterChip(
                        selected = role == "sub",
                        onClick = { role = "sub" },
                        label = { Text("Субагент") },
                    )
                }
                VSpace(8)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Имя") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Системный промпт") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                Text("Эндпоинт", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    endpoints.forEach { e ->
                        FilterChip(
                            selected = e.id == endpointId,
                            onClick = { endpointId = e.id; model = "" },
                            label = { Text(e.name, maxLines = 1) },
                        )
                    }
                }
                VSpace(8)
                Text("Модель", style = MaterialTheme.typography.labelSmall)
                if (models.isEmpty()) {
                    Text(
                        "Нет моделей — добавьте их на экране «Эндпоинты»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(120.dp)) {
                        items(models.distinct(), key = { it }) { m ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(m, style = MaterialTheme.typography.bodyMedium)
                                FilterChip(
                                    selected = m == model,
                                    onClick = { model = m },
                                    label = { Text("выбрать") },
                                )
                            }
                        }
                    }
                }
                VSpace(8)
                Text("Температура: %.2f".format(temp), style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = temp,
                    onValueChange = { temp = it },
                    valueRange = 0f..2f,
                )
                VSpace(4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = web, onCheckedChange = { web = it })
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "  Веб-поиск перед задачей (turboseek)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name.trim(), prompt.trim(), endpointId, model.trim(), temp, role, web)
                },
                enabled = name.isNotBlank() && endpointId.isNotBlank() && model.isNotBlank(),
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}