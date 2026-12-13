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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uniffi.grokbot_core.EndpointInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndpointsScreen(vm: AppViewModel) {
    val endpoints = vm.endpoints.value
    var editing by remember { mutableStateOf<EndpointInfo?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var modelsForId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Эндпоинты") }) },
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
            item { SectionHeader("Список (${endpoints.size})") }
            if (endpoints.isEmpty()) {
                item {
                    Text(
                        "Пока нет эндпоинтов. Добавьте OpenAI-совместимый API:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            items(endpoints, key = { it.id }) { ep ->
                EndpointCard(
                    ep = ep,
                    onEdit = {
                        editing = ep
                        showDialog = true
                    },
                    onDelete = { vm.deleteEndpoint(ep.id) },
                    onModels = { modelsForId = ep.id },
                )
            }
        }
    }

    if (showDialog) {
        EndpointDialog(
            initial = editing,
            onDismiss = { showDialog = false },
            onSave = { name, baseUrl, apiKey, searchUrl ->
                if (editing == null) {
                    vm.addEndpoint(name, baseUrl, apiKey, searchUrl)
                } else {
                    vm.updateEndpoint(
                        editing!!.id, name, baseUrl, apiKey, searchUrl, editing!!.enabled,
                    )
                }
                showDialog = false
            },
        )
    }

    val target = modelsForId
    if (target != null) {
        ModelsDialog(
            endpoint = endpoints.firstOrNull { it.id == target }!!,
            vm = vm,
            onDismiss = { modelsForId = null },
        )
    }
}

@Composable
private fun EndpointCard(
    ep: EndpointInfo,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onModels: () -> Unit,
) {
    GrokCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(ep.name, style = MaterialTheme.typography.titleLarge)
                VSpace(2)
                Text(
                    ep.baseUrl,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = ep.enabled, onCheckedChange = null)
        }
        VSpace(8)
        LabeledText("Модели", ep.models.size.toString())
        if (ep.searchUrl.isNotBlank()) {
            VSpace(2)
            LabeledText("Поиск", ep.searchUrl)
        }
        VSpace(12)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onModels) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.height(4.dp))
                Text("Модели")
            }
            OutlinedButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = null)
                Spacer(Modifier.height(4.dp))
                Text("Изменить")
            }
            OutlinedButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = null)
                Text("Удалить")
            }
        }
    }
}

@Composable
private fun EndpointDialog(
    initial: EndpointInfo?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "") }
    var apiKey by remember { mutableStateOf(initial?.apiKey ?: "") }
    var searchUrl by remember { mutableStateOf(initial?.searchUrl ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Новый эндпоинт" else "Изменить эндпоинт") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL (напр. https://api.paxsenix.org/v1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(8)
                OutlinedTextField(
                    value = searchUrl,
                    onValueChange = { searchUrl = it },
                    label = { Text("URL веб-поиска (turboseek, опц.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), baseUrl.trim(), apiKey.trim(), searchUrl.trim()) },
                enabled = name.isNotBlank() && baseUrl.isNotBlank(),
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ModelsDialog(
    endpoint: EndpointInfo,
    vm: AppViewModel,
    onDismiss: () -> Unit,
) {
    var fetch by remember { mutableStateOf(false) }
    val loaded = remember { mutableStateListOf<String>() }
    val selected = remember { mutableStateListOf<String>().apply { addAll(endpoint.models) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Модели: ${endpoint.name}") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            fetch = true
                            vm.fetchModels(endpoint.id) { list ->
                                loaded.clear()
                                loaded.addAll(list)
                            }
                        },
                    ) {
                        Text("Загрузить с /models")
                    }
                }
                VSpace(8)
                Text(
                    "Доступно: ${if (loaded.isEmpty()) "— нажмите загрузить —" else loaded.size}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items((if (loaded.isEmpty()) endpoint.models else loaded).distinct(), key = { it }) { m ->
                        val isSel = selected.contains(m)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                m,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal,
                            )
                            TextButton(onClick = {
                                if (isSel) selected.remove(m) else selected.add(m)
                            }) { Text(if (isSel) "Убрать" else "Выбрать") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.setModels(endpoint.id, selected.toList())
                onDismiss()
            }) { Text("Сохранить (${selected.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}