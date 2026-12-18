package com.jarvis.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private sealed class MdBlock {
    data class Paragraph(val text: String) : MdBlock()
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Bullet(val text: String) : MdBlock()
    data class Numbered(val number: String, val text: String) : MdBlock()
    data class Code(val lang: String, val code: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
}

@Composable
fun MarkdownText(
    markdown: String,
    textColor: Color = Color(0xFFECEEF2),
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseBlocks(markdown) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 20.sp
                        2 -> 17.sp
                        else -> 15.5.sp
                    }
                    Text(
                        text = parseInline(block.text),
                        color = Color(0xFFF8FAFC),
                        fontSize = size,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = (size.value + 7).sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInline(block.text),
                        color = textColor,
                        fontSize = 15.sp,
                        lineHeight = 23.sp
                    )
                }

                is MdBlock.Bullet -> {
                    Row(modifier = Modifier.padding(start = 6.dp)) {
                        Text(
                            text = "•",
                            color = Color(0xFF7C9CFF),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Text(
                            text = parseInline(block.text),
                            color = textColor,
                            fontSize = 15.sp,
                            lineHeight = 23.sp
                        )
                    }
                }

                is MdBlock.Numbered -> {
                    Row(modifier = Modifier.padding(start = 4.dp)) {
                        Text(
                            text = "${block.number}.",
                            color = Color(0xFF7C9CFF),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = parseInline(block.text),
                            color = textColor,
                            fontSize = 15.sp,
                            lineHeight = 23.sp
                        )
                    }
                }

                is MdBlock.Code -> CodeBlockCard(block.lang, block.code)

                is MdBlock.Table -> MarkdownTable(block.headers, block.rows, textColor)
            }
        }
    }
}

@Composable
private fun CodeBlockCard(lang: String, code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0A0C10))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141820))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = lang.ifBlank { "code" }.lowercase(),
                color = Color(0xFF8E96A4),
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "Copy code",
                    tint = if (copied) Color(0xFF5EEAD4) else Color(0xFF8E96A4),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (copied) "Copied" else "Copy",
                    color = if (copied) Color(0xFF5EEAD4) else Color(0xFF8E96A4),
                    fontSize = 11.sp
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = code,
                color = Color(0xFFD6DEEB),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun MarkdownTable(headers: List<String>, rows: List<List<String>>, textColor: Color) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF131720))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .background(Color(0xFF1C2230))
                .padding(vertical = 10.dp, horizontal = 12.dp)
        ) {
            for (i in 0 until colCount) {
                Text(
                    text = parseInline(headers.getOrElse(i) { "" }),
                    color = Color(0xFFF8FAFC),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(150.dp).padding(end = 10.dp)
                )
            }
        }
        // Data Rows
        rows.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier
                    .background(if (rIdx % 2 == 1) Color.White.copy(alpha = 0.02f) else Color.Transparent)
                    .padding(vertical = 9.dp, horizontal = 12.dp)
            ) {
                for (i in 0 until colCount) {
                    Text(
                        text = parseInline(row.getOrElse(i) { "" }),
                        color = textColor,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.width(150.dp).padding(end = 10.dp)
                    )
                }
            }
        }
    }
}

private fun parseBlocks(input: String): List<MdBlock> {
    val lines = input.replace("\r\n", "\n").lines()
    val result = mutableListOf<MdBlock>()
    var i = 0

    while (i < lines.size) {
        val raw = lines[i]
        val trimmed = raw.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced Code Block
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val sb = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (sb.isNotEmpty()) sb.append("\n")
                sb.append(lines[i])
                i++
            }
            if (i < lines.size) i++ // skip closing ```
            result.add(MdBlock.Code(lang, sb.toString()))
            continue
        }

        // Markdown Table
        if (trimmed.startsWith("|") && i + 1 < lines.size && isTableDivider(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(splitTableRow(lines[i].trim()))
                i++
            }
            result.add(MdBlock.Table(headers, rows))
            continue
        }

        // Headings
        val headingMatch = Regex("^(#{1,3})\\s+(.*)$").find(trimmed)
        if (headingMatch != null) {
            result.add(MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2]))
            i++
            continue
        }

        // Bullet List
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) {
            result.add(MdBlock.Bullet(trimmed.drop(2).trim()))
            i++
            continue
        }

        // Numbered List
        val numMatch = Regex("^(\\d+)\\.\\s+(.*)$").find(trimmed)
        if (numMatch != null) {
            result.add(MdBlock.Numbered(numMatch.groupValues[1], numMatch.groupValues[2]))
            i++
            continue
        }

        // Paragraph (group consecutive plain lines)
        val para = StringBuilder(trimmed)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (next.isEmpty() || next.startsWith("```") || next.startsWith("#") ||
                next.startsWith("- ") || next.startsWith("* ") || next.startsWith("|") ||
                Regex("^\\d+\\.\\s+").containsMatchIn(next)
            ) break
            para.append("\n").append(next)
            i++
        }
        result.add(MdBlock.Paragraph(para.toString()))
    }
    return result
}

private fun isTableDivider(line: String): Boolean {
    return line.startsWith("|") && line.contains("-") && line.replace(Regex("[|\\-:\\s]"), "").isEmpty()
}

private fun splitTableRow(line: String): List<String> {
    return line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
}

private fun parseInline(text: String): AnnotatedString = buildAnnotatedString {
    var idx = 0
    val len = text.length
    while (idx < len) {
        when {
            text.startsWith("**", idx) -> {
                val end = text.indexOf("**", idx + 2)
                if (end != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color(0xFFF8FAFC)))
                    append(text.substring(idx + 2, end))
                    pop()
                    idx = end + 2
                } else {
                    append("**")
                    idx += 2
                }
            }
            text.startsWith("`", idx) -> {
                val end = text.indexOf("`", idx + 1)
                if (end != -1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = Color(0xFF232936),
                            color = Color(0xFF93C5FD),
                            fontSize = 13.5.sp
                        )
                    )
                    append(" ${text.substring(idx + 1, end)} ")
                    pop()
                    idx = end + 1
                } else {
                    append("`")
                    idx++
                }
            }
            text.startsWith("*", idx) -> {
                val end = text.indexOf("*", idx + 1)
                if (end != -1 && end > idx + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(idx + 1, end))
                    pop()
                    idx = end + 1
                } else {
                    append("*")
                    idx++
                }
            }
            else -> {
                append(text[idx])
                idx++
            }
        }
    }
}
