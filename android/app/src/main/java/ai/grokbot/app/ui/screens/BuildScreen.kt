package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.SectionHeader
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Экран «Build» 1:1 как в Grok: список ботов/агентов с аватарками
 * (MD3-шейп по роли), создание и редактирование.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildScreen(vm: AppViewModel) {
    val agents = vm.agents.value
    var editing by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(title = { Text("Боты и агенты") })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editId = null
                editing = true
            }) { Icon(Icons.Filled.Add, contentDescription = "Создать") }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { SectionHeader("Главные агенты") }
            items(agents.filter { it.role == "main" }, key = { it.id }) { a ->
                AgentCard(a, vm) {
                    editId = a.id
                    editing = true
                }
            }
            item { SectionHeader("Субагенты") }
            items(agents.filter { it.role == "sub" }, key = { it.id }) { a ->
                AgentCard(a, vm) {
                    editId = a.id
                    editing = true
                }
            }
        }
    }

    if (editing) {
        AgentEditorDialog(
            agents = vm.agents.value,
            existing = vm.agents.value.firstOrNull { it.id == editId },
            endpoints = vm.endpoints.value,
            onDismiss = { editing = false },
            onSave = { name, prompt, epId, model, temp, role, web ->
                if (editId == null) {
                    vm.addAgent(name, prompt, epId, model, temp, role, web)
                } else {
                    vm.updateAgent(editId!!, name, prompt, epId, model, temp, role, web)
                }
                editing = false
            },
            onDelete = editId?.let { id -> { vm.deleteAgent(id); editing = false } },
        )
    }
}

/** Аватар агента: MD3-шейп по роли (main=круг, sub=скруглённый квадрат,
 *  системный=«капля»), цвет по хэшу имени, монограмма. */
@Composable
fun AgentAvatar(name: String, role: String, size: Int = 48) {
    val shape = when (role) {
        "sub" -> RoundedCornerShape(percent = 30)
        else -> CircleShape
    }
    val hue = (name.hashCode().mod(360)).toFloat()
    val color = Color.hsv(hue.coerceAtLeast(30f), 0.55f, 0.85f)
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(color, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1).uppercase(),
            color = Color.Black,
            fontWeight = FontWeight.Medium,
            fontSize = (size / 2.4).sp,
        )
    }
}

@Composable
private fun AgentCard(
    a: uniffi.grokbot_core.AgentInfo,
    vm: AppViewModel,
    onEdit: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentAvatar(a.name, a.role)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleLarge)
                VSpace(2)
                Text(
                    a.systemPrompt.ifBlank { "Без промпта" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
                VSpace(4)
                Text(
                    "${a.model.model} · t=${"%.2f".format(a.temperature)}" +
                        if (a.useWebSearch) " · web" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Add, contentDescription = "Изменить")
            }
            IconButton(onClick = { vm.deleteAgent(a.id) }) {
                Icon(Icons.Filled.Add, contentDescription = "Удалить")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentEditorDialog(
    agents: List<uniffi.grokbot_core.AgentInfo>,
    existing: uniffi.grokbot_core.AgentInfo?,
    endpoints: List<uniffi.grokbot_core.EndpointInfo>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Float, String, Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var prompt by remember { mutableStateOf(existing?.systemPrompt ?: "") }
    var role by remember { mutableStateOf(existing?.role ?: "main") }
    var endpointId by remember {
        mutableStateOf(existing?.model?.endpointId ?: endpoints.firstOrNull()?.id ?: "")
    }
    var model by remember { mutableStateOf(existing?.model?.model ?: "") }
    var temp by remember { mutableStateOf(existing?.temperature ?: 0.7f) }
    var web by remember { mutableStateOf(existing?.useWebSearch ?: false) }

    val models = endpoints.firstOrNull { it.id == endpointId }?.models ?: emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Новый агент" else "Изменить агента") },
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
                    label = { Text("Как должен вести себя агент?") },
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
                            label = { Text(e.name) },
                        )
                    }
                }
                VSpace(8)
                Text("Модель", style = MaterialTheme.typography.labelSmall)
                if (models.isEmpty()) {
                    Text(
                        "Нет моделей — добавьте на экране «Эндпоинты»",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(120.dp)) {
                        items(models.distinct(), key = { it }) { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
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
                Text(
                    "Температура: %.2f".format(temp),
                    style = MaterialTheme.typography.labelSmall,
                )
                Slider(value = temp, onValueChange = { temp = it }, valueRange = 0f..2f)
                VSpace(4)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = web, onCheckedChange = { web = it })
                    Spacer(Modifier.width(6.dp))
                    Text("Веб-поиск перед задачей", style = MaterialTheme.typography.bodyMedium)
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
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Удалить", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}