package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.SectionHeader
import ai.grokbot.app.ui.components.VSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private data class SettingsItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/**
 * Экран настроек 1:1 как меню Grok: список секций с рядами
 * (Customize / Memory / Connectors / Automations / Shared links /
 * Recently deleted) + наши (Эндпоинты, Экспорт, О приложении).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val context = LocalContext.current
    var exported by remember { mutableStateOf<String?>(null) }
    var showState by remember { mutableStateOf(false) }

    androidx.compose.material3.Scaffold(
        topBar = { TopAppBar(title = { Text("Ещё") }) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionHeader("Кастомизация")
            SettingsRow(
                SettingsItem(
                    title = "Customize",
                    subtitle = "Пресеты поведения агента",
                    icon = Icons.Filled.Tune,
                    onClick = { /* T3.11 — экран кастомизации */ },
                )
            )
            SettingsRow(
                SettingsItem(
                    title = "Memory",
                    subtitle = "Факты памяти (${vm.tasks.value.size} задач)",
                    icon = Icons.Filled.Memory,
                    onClick = { /* T4.11 — экран памяти */ },
                )
            )
            SettingsRow(
                SettingsItem(
                    title = "Automations",
                    subtitle = "Расписания и триггеры",
                    icon = Icons.Filled.Autorenew,
                    onClick = { /* T4.6 — экран автоматизаций */ },
                )
            )

            SectionHeader("Сеть и данные")
            SettingsRow(
                SettingsItem(
                    title = "Endpoints",
                    subtitle = "${vm.endpoints.value.size} эндпоинтов, ключи, веб-поиск",
                    icon = Icons.Filled.Cloud,
                    onClick = { /* навигировать на EndpointsScreen */ },
                )
            )
            SettingsRow(
                SettingsItem(
                    title = "Shared links",
                    subtitle = "Опубликованные конфигурации",
                    icon = Icons.Filled.Share,
                    onClick = {},
                )
            )
            SettingsRow(
                SettingsItem(
                    title = "Recently deleted",
                    subtitle = "Восстановление чатов",
                    icon = Icons.Filled.DeleteSweep,
                    onClick = {},
                )
            )
            SettingsRow(
                SettingsItem(
                    title = "Экспорт конфигурации",
                    subtitle = "Поделиться state.json (без ключей)",
                    icon = Icons.Filled.Share,
                    onClick = {
                    vm.exportState { json ->
                        exported = json
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, json)
                        }
                        context.startActivity(
                            android.content.Intent.createChooser(send, "Поделиться"),
                        )
                    }
                },
                )
            )

            SectionHeader("О приложении")
            SettingsRow(
                SettingsItem(
                    title = "GrokBot 0.1.0",
                    subtitle = "Нативный Android, MD3, Rust-ядро",
                    icon = Icons.Filled.Info,
                    onClick = { showState = !showState },
                )
            )
            if (showState) {
                Box(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(16.dp),
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    Text(
                        exported ?: "Нажмите «Экспорт конфигурации», чтобы увидеть состояние",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsRow(
    item: SettingsItem,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = item.onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            item.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleLarge)
            VSpace(2)
            Text(
                item.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}