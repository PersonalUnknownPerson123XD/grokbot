package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokCard
import ai.grokbot.app.ui.components.LabeledText
import ai.grokbot.app.ui.components.SectionHeader
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val context = LocalContext.current
    var exported by remember { mutableStateOf<String?>(null) }
    var showState by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text("Ещё") }) }) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionHeader("Приложение") }
            item {
                GrokCard {
                    Text("GrokBot", style = MaterialTheme.typography.titleLarge)
                    VSpace(4)
                    Text(
                        "Клинрум-клиент в духе Grok: нативный Android, Material Design 3, " +
                            "Rust-ядро (OpenAI-совместимые эндпоинты, сабагенты, веб-поиск " +
                            "через Turboseek).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VSpace(12)
                    LabeledText("Версия", "0.1.0")
                    VSpace(12)
                    Button(onClick = { showState = !showState }) {
                        Text(if (showState) "Скрыть состояние" else "Показать состояние (JSON)")
                    }
                    if (showState) {
                        VSpace(8)
                        val scroll = rememberScrollState()
                        Text(
                            exported ?: stateSnapshot(vm),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .height(300.dp)
                                .verticalScroll(scroll),
                        )
                    }
                    VSpace(12)
                    OutlinedButton(onClick = {
                        vm.exportState { json ->
                            exported = json
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(
                                android.content.Intent.createChooser(send, "Поделиться состоянием"),
                            )
                        }
                    }) { Text("Экспортировать конфигурацию") }
                }
            }
            item { SectionHeader("Как пользоваться") }
            item {
                GrokCard {
                    listOf(
                        "1. Эндпоинты: base_url + API-ключ (и опц. URL веб-поиска).",
                        "2. Агенты: главный — для чатов, субагент — для делегируемых задач.",
                        "3. Чаты: пишите сообщения, ответы стримятся.",
                        "4. В чате кнопка «+ задача» ставит задачу субагенту.",
                    ).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodyMedium)
                        VSpace(4)
                    }
                }
            }
            item {
                Text(
                    "Пресет PaxSenix: base_url=https://api.paxsenix.org/v1, " +
                        "search_url=https://api.paxsenix.org/ai-search/turboseek",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun stateSnapshot(vm: AppViewModel): String =
    "endpoints=${vm.endpoints.value.size}, agents=${vm.agents.value.size}, " +
        "chats=${vm.chats.value.size}, tasks=${vm.tasks.value.size}"