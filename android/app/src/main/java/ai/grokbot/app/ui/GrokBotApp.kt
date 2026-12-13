package ai.grokbot.app.ui

import ai.grokbot.app.ui.screens.AgentsScreen
import ai.grokbot.app.ui.screens.ChatScreen
import ai.grokbot.app.ui.screens.ChatsScreen
import ai.grokbot.app.ui.screens.EndpointsScreen
import ai.grokbot.app.ui.screens.SettingsScreen
import ai.grokbot.app.ui.theme.GrokBotTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adb
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private data class Dest(val route: String, val label: String, val icon: ImageVector)

private val bottomDests = listOf(
    Dest("chats", "Чаты", Icons.Filled.Chat),
    Dest("agents", "Агенты", Icons.Filled.Adb),
    Dest("endpoints", "Эндпоинты", Icons.Filled.Dns),
    Dest("settings", "Ещё", Icons.Filled.Settings),
)

@Composable
fun GrokBotApp(vm: AppViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = bottomDests.any { it.route == route }

    GrokBotTheme {
        Scaffold(
            bottomBar = {
                if (showBar) {
                    NavigationBar {
                        bottomDests.forEach { dest ->
                            NavigationBarItem(
                                selected = route == dest.route,
                                onClick = {
                                    if (route != dest.route) {
                                        nav.navigate(dest.route) {
                                            popUpTo("chats") { inclusive = route == "chats" }
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = "chats",
                modifier = Modifier.padding(padding),
            ) {
                composable("chats") {
                    ChatsScreen(
                        vm = vm,
                        onOpenChat = { id -> nav.navigate("chat/$id") },
                    )
                }
                composable("agents") { AgentsScreen(vm) }
                composable("endpoints") { EndpointsScreen(vm) }
                composable("settings") { SettingsScreen(vm) }
                composable(
                    route = "chat/{chatId}",
                    arguments = listOf(navArgument("chatId") { type = NavType.StringType }),
                ) { entry ->
                    val chatId = entry.arguments?.getString("chatId")
                    ChatScreen(
                        vm = vm,
                        chatId = chatId,
                        onBack = { nav.popBackStack() },
                    )
                }
            }
        }
    }
}