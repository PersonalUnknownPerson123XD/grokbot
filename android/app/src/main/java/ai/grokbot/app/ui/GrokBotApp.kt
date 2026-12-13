package ai.grokbot.app.ui

import ai.grokbot.app.ui.screens.AskScreen
import ai.grokbot.app.ui.screens.Bot2BotScreen
import ai.grokbot.app.ui.screens.BuildScreen
import ai.grokbot.app.ui.screens.ComputerAgentScreen
import ai.grokbot.app.ui.screens.EndpointsScreen
import ai.grokbot.app.ui.screens.HistoryScreen
import ai.grokbot.app.ui.screens.ImagineScreen
import ai.grokbot.app.ui.screens.OnboardingScreen
import ai.grokbot.app.ui.screens.SettingsScreen
import ai.grokbot.app.ui.theme.GrokBotTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.launch

private data class DrawerItem(val label: String, val icon: ImageVector)

private val drawerItems = listOf(
    DrawerItem("История", Icons.Filled.History),
    DrawerItem("Бот2бот", Icons.Filled.Forum),
    DrawerItem("Компьютер-агент", Icons.Filled.DesktopWindows),
    DrawerItem("Агенты", Icons.Filled.Memory),
    DrawerItem("Эндпоинты", Icons.Filled.Cloud),
    DrawerItem("Автоматизации", Icons.Filled.Autorenew),
    DrawerItem("Кастомизация", Icons.Filled.Tune),
    DrawerItem("Настройки", Icons.Filled.Settings),
)

/**
 * Шелл приложения 1:1 как Grok: топбар с табами Ask/Imagine/Build,
 * гамбургер → drawer-меню (история, агенты, эндпоинты, автоматизации,
 * кастомизация, настройки).
 */
@Composable
fun GrokBotApp(vm: AppViewModel) {
    var tab by remember { mutableStateOf(0) }
    var drawerScreen by remember { mutableStateOf<String?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val needOnboarding = vm.endpoints.value.isEmpty()
    var onboardingDone by remember { mutableStateOf(false) }

    GrokBotTheme {
        if (needOnboarding && !onboardingDone) {
            OnboardingScreen(
                vm = vm,
                onDone = {
                    onboardingDone = true
                    vm.refreshAll()
                },
            )
            return@GrokBotTheme
        }

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet {
                    Column(modifier = Modifier.padding(vertical = 12.dp)) {
                        Text(
                            "GrokBot",
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
                        )
                        HorizontalDivider()
                        drawerItems.forEach { item ->
                            NavigationDrawerItem(
                                label = { Text(item.label) },
                                icon = { Icon(item.icon, contentDescription = null) },
                                selected = drawerScreen == item.label,
                                onClick = {
                                    drawerScreen = item.label
                                    scope.launch { drawerState.close() }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                }
            },
        ) {
            Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    when (drawerScreen) {
                        "История" -> HistoryScreen(vm, onOpenChat = { id ->
                            vm.selectChat(id)
                            drawerScreen = null
                            tab = 0
                        })
                        "Бот2бот" -> Bot2BotScreen(vm, onBack = { drawerScreen = null })
                        "Компьютер-агент" -> ComputerAgentScreen(vm, onBack = { drawerScreen = null })
                        "Агенты" -> BuildScreen(vm)
                        "Эндпоинты" -> EndpointsScreen(vm)
                        "Кастомизация" -> SettingsScreen(vm)
                        "Автоматизации" -> SettingsScreen(vm)
                        "Настройки" -> SettingsScreen(vm)
                        null -> when (tab) {
                            0 -> AskScreen(
                                vm = vm,
                                tabIndex = tab,
                                onTab = { tab = it },
                                onMenu = { scope.launch { drawerState.open() } },
                                onNewChat = { vm.createChat("Новый чат", vm.agents.value.firstOrNull { it.role == "main" }?.id ?: "") },
                            )
                            1 -> ImagineScreen(vm, tab, { tab = it }, { scope.launch { drawerState.open() } })
                            2 -> BuildScreen(vm)
                            else -> AskScreen(vm, 0, { tab = it }, { scope.launch { drawerState.open() } }, {})
                        }
                    }
                }
            }
        }
    }
}