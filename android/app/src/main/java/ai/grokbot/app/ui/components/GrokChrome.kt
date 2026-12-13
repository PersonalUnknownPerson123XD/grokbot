package ai.grokbot.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Топбар 1:1 как в Grok: слева круг с гамбургером, по центру табы,
 * справа круговая action-кнопка.
 */
@Composable
fun GrokTopBar(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onMenu: () -> Unit,
    actionIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Гамбургер в круге
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Filled.Menu, contentDescription = "Меню")
            }
        }
        // Табы по центру
        TabRow(
            selectedTabIndex = selected,
            modifier = Modifier.weight(1f),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            divider = {},
            indicator = { tabPositions ->
                if (selected in tabPositions.indices) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.onSurface)
                            .let { m ->
                                // индикатор активного таба
                                tabPositions[selected].let { pos ->
                                    m.then(
                                        Modifier.padding(
                                            start = pos.left,
                                            end = tabPositions.last().right - pos.right,
                                        )
                                    )
                                }
                            },
                    )
                }
            },
        ) {
            tabs.forEachIndexed { i, title ->
                Tab(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        title,
                        fontWeight = if (i == selected) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        }
        // Круговая action-кнопка
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            actionIcon()
        }
    }
}

/**
 * Нижний инпут-пил 1:1 как в Grok: «Ask anything…», кнопка «+»,
 * чип «Auto», белая пилюля «Speak».
 */
@Composable
fun GrokInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttach: () -> Unit,
    onSpeak: () -> Unit,
    onAutoClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Ask anything...",
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(28.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        // Поле ввода
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            textStyle = TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 52.dp, end = 8.dp, bottom = 56.dp)
                .heightIn(),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 15.sp,
                        )
                    }
                    inner()
                }
            },
        )
        // Кнопка «+»
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 4.dp)
                .size(40.dp)
                .background(MaterialTheme.colorScheme.background, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onAttach) {
                Icon(Icons.Filled.Add, contentDescription = "Вложения")
            }
        }
        // Чип «Auto»
        AssistChip(
            onClick = onAutoClick,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 52.dp),
            label = { Text("Auto", fontSize = 13.sp) },
            leadingIcon = {
                Icon(
                    Icons.Filled.Bolt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.background,
                labelColor = MaterialTheme.colorScheme.onSurface,
                leadingIconContentColor = MaterialTheme.colorScheme.onSurface,
            ),
            border = AssistChipDefaults.assistChipBorder(
                enabled = true,
                borderColor = MaterialTheme.colorScheme.outline,
            ),
        )
        // Белая пилюля «Speak»
        Button(
            onClick = onSpeak,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .height(40.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.background,
            ),
        ) {
            Icon(
                Icons.Filled.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Speak", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

private fun Modifier.heightIn(min: androidx.compose.ui.unit.Dp = 28.dp) =
    this.then(Modifier.height(min))