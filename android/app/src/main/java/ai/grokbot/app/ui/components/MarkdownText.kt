package ai.grokbot.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Компактный markdown-рендерер для ответов модели:
 * заголовки, жирный/курсив, инлайн-код, блоки кода, списки, ссылки.
 */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Code -> {
                    Text(
                        text = block.code.trimEnd(),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .background(codeBg, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                    )
                }
                is MdBlock.Text -> {
                    Text(
                        text = inline(block.text),
                        style = block.style,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

private sealed interface MdBlock {
    data class Text(val text: String, val style: androidx.compose.ui.text.TextStyle) : MdBlock
    data class Code(val code: String) : MdBlock
}

private fun parseBlocks(src: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val textStyle = androidx.compose.ui.text.TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
    )
    val heading = androidx.compose.ui.text.TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 24.sp,
    )
    val sb = StringBuilder()
    var inCode = false
    val code = StringBuilder()

    fun flushText() {
        if (sb.isNotBlank()) {
            val raw = sb.toString().trim()
            sb.clear()
            if (raw.startsWith("### ")) {
                out += MdBlock.Text(raw.removePrefix("### "), heading)
            } else if (raw.startsWith("## ")) {
                out += MdBlock.Text(raw.removePrefix("## "), heading)
            } else if (raw.startsWith("# ")) {
                out += MdBlock.Text(raw.removePrefix("# "), heading)
            } else if (raw.startsWith("- ") || raw.startsWith("* ")) {
                out += MdBlock.Text("• " + raw.drop(2), textStyle)
            } else {
                out += MdBlock.Text(raw, textStyle)
            }
        } else {
            sb.clear()
        }
    }

    src.lines().forEach { line ->
        if (line.trimStart().startsWith("```")) {
            if (inCode) {
                out += MdBlock.Code(code.toString())
                code.clear()
                inCode = false
            } else {
                flushText()
                inCode = true
            }
        } else if (inCode) {
            code.appendLine(line)
        } else {
            sb.appendLine(line)
        }
    }
    if (inCode && code.isNotBlank()) out += MdBlock.Code(code.toString())
    flushText()
    return out
}

private fun inline(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    fun emitPlain(s: String) = append(s)
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > 0) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { emitPlain(text[i].toString()); i++ }
            }
            text.startsWith("`", i) -> {
                val end = text.indexOf("`", i + 1)
                if (end > 0) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else { emitPlain(text[i].toString()); i++ }
            }
            text.startsWith("[", i) -> {
                val mid = text.indexOf("](", i)
                val end = if (mid > 0) text.indexOf(")", mid) else -1
                if (mid > 0 && end > 0) {
                    val label = text.substring(i + 1, mid)
                    withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFF6EA8FE), textDecoration = TextDecoration.Underline)) {
                        append(label)
                    }
                    i = end + 1
                } else { emitPlain(text[i].toString()); i++ }
            }
            text.startsWith("_", i) && !text.startsWith("__", i) -> {
                val end = text.indexOf("_", i + 1)
                if (end > 0) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { emitPlain(text[i].toString()); i++ }
            }
            else -> { emitPlain(text[i].toString()); i++ }
        }
    }
}

private inline fun androidx.compose.ui.text.AnnotatedString.Builder.withStyle(
    style: SpanStyle,
    block: () -> Unit,
) {
    val idx = length
    block()
    addStyle(style, idx, length)
}