package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

private data class EndpointKindSpec(
    val key: String,
    val title: String,
    val placeholderUrl: String,
    val hint: String,
)

private val kinds = listOf(
    EndpointKindSpec("text", "Текстовая модель", "https://api.paxsenix.org/v1", "chat/completions"),
    EndpointKindSpec("voice", "Голосовая модель", "https://api.voice.example/v1", "stt + tts"),
    EndpointKindSpec("image", "Модель изображений", "https://api.images.example/v1", "images/generations"),
    EndpointKindSpec("video", "Видеомодель", "https://api.video.example/v1", "video/generations"),
    EndpointKindSpec("embedding", "Эмбеддинги (опц.)", "", "embeddings"),
    EndpointKindSpec("computer", "Компьютер-агент", "http://localhost:9222", "CDP / VNC / SSH шлюз"),
)

/**
 * Онбординг «в духе Grok»: первый экран вместо логина Grok —
 * настройка эндпоинтов по типам моделей и первого агента.
 */
@Composable
fun OnboardingScreen(vm: AppViewModel, onDone: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    var agentName by remember { mutableStateOf("Grok") }
    var agentPrompt by remember { mutableStateOf("Ты — полезный ассистент.") }
    val created = remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
    ) {
        // Прогресс
        LinearProgressIndicator(
            progress = { (step + 1) / 4f },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(24.dp))

        when (step) {
            0 -> Column {
                Text(
                    "GrokBot",
                    fontSize = 40.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                VSpace(12)
                Text(
                    "Нативный клиент с OpenAI-совместимыми эндпоинтами.\n" +
                        "Без аккаунтов — только API-ключи.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { step = 1 },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                ) { Text("Начать", fontSize = 16.sp) }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text("Настроить вручную потом")
                }
            }

            1 -> Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    "Эндпоинты",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                VSpace(4)
                Text(
                    "Добавьте API для каждого типа модели. Можно пропустить и добавить позже.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                ) {
                    items(kinds.size) { i ->
                        val k = kinds[i]
                        EndpointCard(
                            spec = k,
                            onAdd = { name, url, key, search ->
                                vm.addEndpoint(name, url, key, search)
                            },
                        )
                    }
                }
                Row {
                    OutlinedButton(onClick = { step = 0 }) { Text("Назад") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { step = 2; vm.refreshAll() }) { Text("Далее") }
                }
            }

            2 -> Column(modifier = Modifier.fillMaxSize()) {
                Text(
                    "Первый агент",
                    fontSize = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                VSpace(16)
                OutlinedTextField(
                    value = agentName,
                    onValueChange = { agentName = it },
                    label = { Text("Имя агента") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(10)
                OutlinedTextField(
                    value = agentPrompt,
                    onValueChange = { agentPrompt = it },
                    label = { Text("Как должен вести себя агент?") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(10)
                val endpoints = vm.endpoints.value
                val mainAgent = endpoints.firstOrNull()
                Text(
                    if (mainAgent == null) {
                        "Сначала добавьте текстовый эндпоинт на шаге «Эндпоинты»"
                    } else {
                        "Модель будет выбрана из эндпоинта «${mainAgent.name}»"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (mainAgent == null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Row {
                    OutlinedButton(onClick = { step = 1 }) { Text("Назад") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val ep = vm.endpoints.value.firstOrNull()
                            val model = ep?.models?.firstOrNull()
                            if (ep != null && !model.isNullOrBlank()) {
                                vm.addAgent(
                                    agentName.trim().ifBlank { "Grok" },
                                    agentPrompt.trim(),
                                    ep.id,
                                    model,
                                    0.7f,
                                    "main",
                                    false,
                                )
                                created.value = true
                            }
                            step = 3
                        },
                    ) { Text("Создать") }
                }
            }

            3 -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Готово!",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                VSpace(8)
                Text(
                    if (created.value) {
                        "Агент «$agentName» создан. Откройте Ask и спросите что угодно."
                    } else {
                        "Агента не создали — добавьте его на вкладке Build."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { vm.refreshAll(); onDone() },
                    shape = RoundedCornerShape(28.dp),
                ) { Text("В приложение", fontSize = 16.sp) }
            }
        }
    }
}

@Composable
private fun EndpointCard(spec: EndpointKindSpec, onAdd: (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf(spec.title) }
    var url by remember { mutableStateOf(spec.placeholderUrl) }
    var key by remember { mutableStateOf("") }
    var search by remember { mutableStateOf(if (spec.key == "text") "https://api.paxsenix.org/ai-search/turboseek" else "") }
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(spec.title, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.weight(1f))
                if (spec.hint.isNotBlank()) {
                    Text(
                        spec.hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (expanded) {
                VSpace(8)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(6)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VSpace(6)
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("API-ключ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (spec.key == "text") {
                    VSpace(6)
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        label = { Text("URL веб-поиска (turboseek)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                VSpace(8)
                Row {
                    TextButton(onClick = { expanded = false }) { Text("Свернуть") }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            onAdd(name.trim(), url.trim(), key.trim(), search.trim())
                            expanded = false
                        },
                        enabled = url.isNotBlank(),
                    ) { Text("Добавить") }
                }
            } else {
                VSpace(6)
                OutlinedButton(onClick = { expanded = true }) {
                    Text(if (url.isBlank()) "Настроить" else "Изменить")
                }
            }
        }
    }
}