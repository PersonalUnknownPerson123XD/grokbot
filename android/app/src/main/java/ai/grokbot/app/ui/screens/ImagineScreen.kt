package ai.grokbot.app.ui.screens

import ai.grokbot.app.ui.AppViewModel
import ai.grokbot.app.ui.components.GrokTopBar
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class ImagineTemplate(
    val title: String,
    val subtitle: String,
    val colors: List<Color>,
)

private val carouselTemplates = listOf(
    ImagineTemplate("Animate your photos", "", listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))),
    ImagineTemplate("Style", "", listOf(Color(0xFFF59E0B), Color(0xFFEF4444))),
    ImagineTemplate("Restyle", "", listOf(Color(0xFF10B981), Color(0xFF06B6D4))),
    ImagineTemplate("Upscale", "", listOf(Color(0xFFEC4899), Color(0xFF8B5CF6))),
    ImagineTemplate("Vlog", "", listOf(Color(0xFF64748B), Color(0xFF0EA5E9))),
)

private val gridTemplates = listOf(
    ImagineTemplate("Photo Edit", "Правьте фото текстом", listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6))),
    ImagineTemplate("ReImagine", "Переосмыслите кадр", listOf(Color(0xFF7C2D12), Color(0xFFF59E0B))),
    ImagineTemplate("Animate", "Оживите фото", listOf(Color(0xFF064E3B), Color(0xFF10B981))),
    ImagineTemplate("Try On", "Примерка образов", listOf(Color(0xFF831843), Color(0xFFEC4899))),
    ImagineTemplate("Restyle", "Смена стиля", listOf(Color(0xFF4C1D95), Color(0xFF8B5CF6))),
    ImagineTemplate("Upscale", "Апскейл 4K", listOf(Color(0xFF0F172A), Color(0xFF38BDF8))),
)

/**
 * Экран «Imagine» 1:1 как в Grok: карусель «Animate your photos» + сетка
 * «Featured Templates» + нижний инпут «Type to imagine».
 */
@Composable
fun ImagineScreen(
    vm: AppViewModel,
    tabIndex: Int,
    onTab: (Int) -> Unit,
    onMenu: () -> Unit,
) {
    var prompt by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        GrokTopBar(
            tabs = listOf("Ask", "Imagine", "Build"),
            selected = tabIndex,
            onSelect = onTab,
            onMenu = onMenu,
            actionIcon = {
                IconButton(onClick = { /* обновить шаблоны */ }) {
                    Icon(Icons.Filled.Tune, contentDescription = "Обновить")
                }
            },
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(
                span = { GridItemSpan(maxLineSpan) },
            ) {
                Column {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Animate your photos", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { /* See All */ }) {
                            Text(
                                "See All >",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(carouselTemplates) { t ->
                            Box(
                                modifier = Modifier
                                    .size(width = 132.dp, height = 176.dp)
                                    .background(
                                        Brush.linearGradient(t.colors),
                                        RoundedCornerShape(16.dp),
                                    ),
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("Featured Templates", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                }
            }
            items(gridTemplates) { t ->
                TemplateCard(t)
            }
        }

        // Нижний инпут «Type to imagine»
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "GB",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text("Type to imagine") },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(28.dp),
                singleLine = true,
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = { /* параметры генерации */ }) {
                Icon(Icons.Filled.Tune, contentDescription = "Параметры")
            }
        }
    }
}

@Composable
private fun TemplateCard(t: ImagineTemplate) {
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.height(200.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(t.colors)),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp),
            ) {
                Text(
                    t.title,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                )
                Text(
                    t.subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                )
            }
        }
    }
}