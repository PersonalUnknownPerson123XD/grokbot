package ai.grokbot.app.ui.screens

import ai.grokbot.app.data.toUserMessage
import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokCard
import ai.grokbot.app.ui.components.VSpace
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Транспорт компьютер-агента (T3.6 / T4.7). */
private enum class Transport(val label: String, val hint: String) {
    Cdp("CDP", "ws://localhost:9222/devtools/page/XXXX"),
    Vnc("VNC", "vnc://host:5900"),
    Ssh("SSH", "ssh://user@host:22"),
}

private const val MAX_LOG_LINES = 20

/**
 * Экран «Компьютер-агент»: выбор транспорта (CDP / VNC / SSH), подключение
 * по URL, навигация (CDP), живой скриншот (base64 → Bitmap), панель действий
 * (клик по x/y, ввод текста) и лог шагов (последние ~20 строк).
 *
 * Все обращения к ядру — через [ai.grokbot.app.data.CoreRepository] из
 * `vm.repoCore()`, в `rememberCoroutineScope()` + `scope.launch`, ошибки
 * попадают в лог.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComputerAgentScreen(vm: AppViewModel, onBack: () -> Unit) {
    val repo = vm.repoCore()
    val scope = rememberCoroutineScope()

    var transport by remember { mutableStateOf(Transport.Cdp) }
    var targetUrl by remember { mutableStateOf(Transport.Cdp.hint) }
    var navUrl by remember { mutableStateOf("") }
    var xText by remember { mutableStateOf("") }
    var yText by remember { mutableStateOf("") }
    var typeText by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var screenshot by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }

    val log = remember { mutableStateListOf<String>() }
    val logState = rememberLazyListState()

    fun addLog(line: String) {
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        log.add("[$stamp] $line")
        while (log.size > MAX_LOG_LINES) log.removeAt(0)
    }

    fun runStep(step: String, block: suspend () -> String?) {
        if (busy) return
        busy = true
        addLog("→ $step")
        scope.launch {
            try {
                val message = block()
                if (message != null) {
                    status = message
                    addLog("✓ $message")
                }
            } catch (e: Throwable) {
                val msg = e.toUserMessage()
                status = msg
                addLog("✗ $msg")
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(log.size) {
        if (log.isNotEmpty()) logState.animateScrollToItem(log.size - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AgentAvatar("Компьютер-агент", "main", size = 32)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Компьютер-агент",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // --- Транспорт ---
            item {
                SectionTitle("Транспорт")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportChip(
                        icon = {
                            Icon(
                                Icons.Filled.DesktopWindows,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = Transport.Cdp.label,
                        selected = transport == Transport.Cdp,
                        onClick = { transport = Transport.Cdp; targetUrl = Transport.Cdp.hint },
                    )
                    TransportChip(
                        icon = {
                            Icon(
                                Icons.Filled.Tv,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = Transport.Vnc.label,
                        selected = transport == Transport.Vnc,
                        onClick = { transport = Transport.Vnc; targetUrl = Transport.Vnc.hint },
                    )
                    TransportChip(
                        icon = {
                            Icon(
                                Icons.Filled.Terminal,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = Transport.Ssh.label,
                        selected = transport == Transport.Ssh,
                        onClick = { transport = Transport.Ssh; targetUrl = Transport.Ssh.hint },
                    )
                }
            }

            // --- Подключение ---
            item {
                GrokCard {
                    Text("Подключение", style = MaterialTheme.typography.titleMedium)
                    VSpace(8)
                    OutlinedTextField(
                        value = targetUrl,
                        onValueChange = { targetUrl = it },
                        label = { Text("URL цели") },
                        placeholder = { Text(transport.hint) },
                        leadingIcon = {
                            Icon(Icons.Filled.Language, contentDescription = null)
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VSpace(8)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = {
                                runStep("подключение ${transport.label}") {
                                    when (transport) {
                                        Transport.Cdp -> repo.computerConnect(targetUrl.trim())
                                        Transport.Vnc -> repo.computerVncHello(targetUrl.trim())
                                        Transport.Ssh -> repo.computerSshProbe(targetUrl.trim())
                                    }
                                }
                            },
                            enabled = !busy && targetUrl.isNotBlank(),
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Подключиться")
                        }
                        if (busy) {
                            Spacer(Modifier.width(12.dp))
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        }
                    }
                    if (status != null) {
                        VSpace(8)
                        Text(
                            status!!,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (transport != Transport.Cdp) {
                        VSpace(4)
                        Text(
                            when (transport) {
                                Transport.Vnc -> "VNC: пока только рукопожатие, кадры — T3.6 фаза 2"
                                else -> "SSH: пока только баннер, сессии — T3.6 фаза 3"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // --- Навигация ---
            item {
                GrokCard {
                    Text("Навигация", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (transport == Transport.Cdp) "CDP: Page.navigate"
                        else "Доступно только для CDP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VSpace(8)
                    OutlinedTextField(
                        value = navUrl,
                        onValueChange = { navUrl = it },
                        label = { Text("URL страницы") },
                        placeholder = { Text("https://example.com") },
                        leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    VSpace(8)
                    Button(
                        onClick = {
                            runStep("переход на ${navUrl.trim()}") {
                                repo.computerNavigate(navUrl.trim())
                            }
                        },
                        enabled = !busy && transport == Transport.Cdp && navUrl.isNotBlank(),
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Перейти")
                    }
                }
            }

            // --- Рабочий стол / скриншот ---
            item {
                GrokCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Экран", style = MaterialTheme.typography.titleMedium)
                        TextButton(
                            onClick = {
                                runStep("скриншот") {
                                    val b64 = repo.computerScreenshot()
                                    screenshot = decodeScreenshot(b64)
                                    "скриншот получен (${
                                        screenshot?.let { "${it.width}×${it.height}" } ?: "не удалось декодировать"
                                    })"
                                }
                            },
                            enabled = !busy && transport == Transport.Cdp,
                        ) {
                            Icon(
                                Icons.Filled.Screenshot,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Скриншот")
                        }
                    }
                    VSpace(8)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant,
                                RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val shot = screenshot
                        if (shot != null) {
                            Image(
                                bitmap = shot.asImageBitmap(),
                                contentDescription = "Скриншот рабочего стола",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Filled.Screenshot,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(40.dp),
                                )
                                VSpace(6)
                                Text(
                                    "Нет скриншота",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // --- Действия ---
            item {
                GrokCard {
                    Text("Действия", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when (transport) {
                            Transport.Cdp -> "Input.dispatchMouseEvent / Input.insertText"
                            Transport.Vnc -> "Доступно только для CDP"
                            else -> "Доступно только для CDP"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VSpace(8)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = xText,
                            onValueChange = { xText = it },
                            label = { Text("X") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedTextField(
                            value = yText,
                            onValueChange = { yText = it },
                            label = { Text("Y") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val x = xText.toDoubleOrNull()
                                val y = yText.toDoubleOrNull()
                                when {
                                    x == null || y == null -> addLog("✗ X/Y — не числа")
                                    else -> runStep("клик ($x, $y)") {
                                        repo.computerClick(x, y)
                                        "клик ($x, $y)"
                                    }
                                }
                            },
                            enabled = !busy && transport == Transport.Cdp,
                        ) {
                            Icon(
                                Icons.Filled.Mouse,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Клик")
                        }
                    }
                    VSpace(8)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = typeText,
                            onValueChange = { typeText = it },
                            label = { Text("Текст") },
                            leadingIcon = { Icon(Icons.Filled.Keyboard, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (typeText.isEmpty()) {
                                    addLog("✗ нечего вводить")
                                } else {
                                    val text = typeText
                                    runStep("ввод «$text»") {
                                        repo.computerType(text)
                                        "введено «$text»"
                                    }
                                }
                            },
                            enabled = !busy && transport == Transport.Cdp,
                        ) { Text("Ввести") }
                    }
                }
            }

            // --- Лог шагов ---
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SectionTitle("Лог шагов")
                    if (log.isNotEmpty()) {
                        TextButton(onClick = { log.clear(); screenshot = null; status = null }) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Очистить", fontSize = 13.sp)
                        }
                    }
                }
                if (log.isEmpty()) {
                    Text(
                        "Шаги появятся здесь",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    GrokCard {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        LazyColumn(
                            state = logState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentPadding = PaddingValues(vertical = 8.dp),
                        ) {
                            items(log) { line ->
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (line.contains("✗")) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                VSpace(4)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Заголовок секции экрана. */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Чип транспорта с иконкой. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransportChip(
    icon: @Composable () -> Unit,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = icon,
    )
}

/** base64 (без data-url префикса) → Bitmap, `null` если декодировать не вышло. */
private fun decodeScreenshot(base64: String): Bitmap? = try {
    val raw = base64.substringAfter("base64,", base64)
    val bytes = Base64.decode(raw, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
} catch (e: Throwable) {
    null
}