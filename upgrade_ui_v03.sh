#!/usr/bin/env bash
set -e

# 1. Update app/build.gradle.kts (adds Material Icons + bumps to v0.3.0)
cat << 'INNER' > app/build.gradle.kts
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.jarvis.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jarvis.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.3.0-ui"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.01.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
INNER

# 2. Create MarkdownText.kt (Native renderer for bold, italic, code blocks, lists, headings & tables)
cat << 'INNER' > app/src/main/java/com/jarvis/ai/MarkdownText.kt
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
INNER

# 3. Upgrade MainActivity.kt (Gemini + Claude inspired Obsidian Pro UI)
cat << 'INNER' > app/src/main/java/com/jarvis/ai/MainActivity.kt
package com.jarvis.ai

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BgCanvas = Color(0xFF0D0F14)
private val BgSurface = Color(0xFF171B22)
private val BgUserBubble = Color(0xFF222834)
private val BorderSubtle = Color.White.copy(alpha = 0.08f)
private val TextPrimary = Color(0xFFECEEF2)
private val TextMuted = Color(0xFF8E96A4)
private val AccentGradient = Brush.linearGradient(
    listOf(Color(0xFF7C9CFF), Color(0xFF5EEAD4))
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { JarvisApp() }
    }
}

@Composable
fun JarvisApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var groqKey by remember { mutableStateOf(prefs.getString("groq_key", "") ?: "") }
    var openRouterKey by remember { mutableStateOf(prefs.getString("or_key", "") ?: "") }
    var showSettings by remember { mutableStateOf(groqKey.isBlank() && openRouterKey.isBlank()) }

    val messages = remember { mutableStateListOf<ChatMsg>() }
    var inputText by remember { mutableStateOf("") }
    var isStreaming by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || isStreaming) return
        inputText = ""

        val pool = buildList {
            if (groqKey.isNotBlank()) add(
                ProviderConfig("groq", "[https://api.groq.com/openai/v1/chat/completions](https://api.groq.com/openai/v1/chat/completions)", groqKey.trim(), "openai/gpt-oss-20b")
            )
            if (openRouterKey.isNotBlank()) add(
                ProviderConfig("openrouter", "[https://openrouter.ai/api/v1/chat/completions](https://openrouter.ai/api/v1/chat/completions)", openRouterKey.trim(), "openrouter/free")
            )
        }

        messages.add(ChatMsg("user", prompt))
        val replyIdx = messages.size
        messages.add(ChatMsg("assistant", ""))
        isStreaming = true

        activeJob = scope.launch {
            listState.animateScrollToItem(messages.lastIndex)
            try {
                var streamed = ""
                val (finalText, winner) = HedgingEngine.streamChat(
                    providers = pool,
                    history = messages.dropLast(1)
                ) { token ->
                    streamed += token
                    launch(Dispatchers.Main) {
                        if (replyIdx < messages.size) {
                            messages[replyIdx] = ChatMsg("assistant", streamed)
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    if (replyIdx < messages.size) {
                        messages[replyIdx] = ChatMsg("assistant", finalText, winner)
                    }
                }
            } catch (_: CancellationException) {
                withContext(Dispatchers.Main) {
                    if (replyIdx < messages.size && messages[replyIdx].content.isBlank()) {
                        messages[replyIdx] = ChatMsg("assistant", "_Generation stopped._")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (replyIdx < messages.size) {
                        messages[replyIdx] = ChatMsg("assistant", "**Error:** ${e.message}")
                    }
                }
            } finally {
                isStreaming = false
                activeJob = null
                if (messages.isNotEmpty()) {
                    listState.animateScrollToItem(messages.lastIndex)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgCanvas)
            .systemBarsPadding()
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Minimalist Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgCanvas.copy(alpha = 0.94f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(AccentGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF0A0D12),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "J.A.R.V.I.S.",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.2.sp
                        )
                        Text(
                            text = if (groqKey.isNotBlank() && openRouterKey.isNotBlank()) "Groq • OpenRouter Failover"
                            else if (groqKey.isNotBlank()) "Groq Active"
                            else if (openRouterKey.isNotBlank()) "OpenRouter Active"
                            else "Add API keys to start",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeaderIconButton(
                        icon = Icons.Rounded.Add,
                        label = "New",
                        onClick = {
                            activeJob?.cancel()
                            messages.clear()
                        }
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Key,
                        label = "Keys",
                        onClick = { showSettings = true }
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)

            // Main Content Area (Centered max 820dp for DeX, full width on phone)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                if (messages.isEmpty()) {
                    EmptyWelcomeState(
                        onSuggestionClick = { sendMessage(it) },
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        items(messages) { msg ->
                            if (msg.role == "user") {
                                UserMessageRow(msg.content)
                            } else {
                                AssistantMessageRow(msg)
                            }
                        }
                    }
                }
            }

            // Floating Composer Dock
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(BgSurface)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(26.dp))
                        .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text("Message J.A.R.V.I.S...", color = TextMuted, fontSize = 15.sp)
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = Color(0xFF7C9CFF),
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f),
                        maxLines = 5
                    )

                    Spacer(Modifier.width(6.dp))

                    val canSend = inputText.isNotBlank()
                    Box(
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isStreaming -> Color(0xFFEF4444).copy(alpha = 0.2f)
                                    canSend -> Color(0xFF7C9CFF)
                                    else -> Color.White.copy(alpha = 0.06f)
                                }
                            )
                            .clickable(enabled = isStreaming || canSend) {
                                if (isStreaming) {
                                    activeJob?.cancel()
                                } else {
                                    sendMessage(inputText)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                            contentDescription = if (isStreaming) "Stop" else "Send",
                            tint = when {
                                isStreaming -> Color(0xFFF87171)
                                canSend -> Color(0xFF0A0D12)
                                else -> TextMuted
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = BgSurface,
            titleContentColor = TextPrimary,
            title = {
                Text("API Keys", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Stored privately on your device. Groq runs first; OpenRouter takes over automatically if Groq fails or hits a limit.",
                        color = TextMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    OutlinedTextField(
                        value = groqKey,
                        onValueChange = { groqKey = it },
                        label = { Text("Groq API Key (gsk_...)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = Color(0xFF7C9CFF),
                            unfocusedBorderColor = BorderSubtle,
                            focusedLabelColor = Color(0xFF7C9CFF),
                            unfocusedLabelColor = TextMuted
                        )
                    )
                    OutlinedTextField(
                        value = openRouterKey,
                        onValueChange = { openRouterKey = it },
                        label = { Text("OpenRouter API Key (sk-or-...)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = Color(0xFF5EEAD4),
                            unfocusedBorderColor = BorderSubtle,
                            focusedLabelColor = Color(0xFF5EEAD4),
                            unfocusedLabelColor = TextMuted
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        prefs.edit()
                            .putString("groq_key", groqKey.trim())
                            .putString("or_key", openRouterKey.trim())
                            .apply()
                        showSettings = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF7C9CFF),
                        contentColor = Color(0xFF0A0D12)
                    )
                ) {
                    Text("Save Keys", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BgSurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun UserMessageRow(content: String) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                .background(BgUserBubble)
                .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = content,
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
        }
    }
}

@Composable
private fun AssistantMessageRow(msg: ChatMsg) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(Color(0xFF19202D))
                .border(1.dp, Color(0xFF7C9CFF).copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color(0xFF7C9CFF),
                modifier = Modifier.size(14.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            if (msg.content.isEmpty()) {
                Text(
                    text = "Thinking...",
                    color = TextMuted,
                    fontSize = 14.sp
                )
            } else {
                MarkdownText(markdown = msg.content, textColor = TextPrimary)
            }

            if (msg.provider != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = msg.provider.uppercase(),
                        color = Color(0xFF5EEAD4),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF5EEAD4).copy(alpha = 0.10f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString(msg.content))
                                copied = true
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy reply",
                            tint = if (copied) Color(0xFF5EEAD4) else TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            color = if (copied) Color(0xFF5EEAD4) else TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyWelcomeState(
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "Explain Kotlin coroutines simply",
        "Compare Groq vs OpenRouter",
        "Draft a quick study plan for today"
    )

    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(AccentGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color(0xFF0A0D12),
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "How can I help today?",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Multi-provider hedged intelligence ready on standby.",
            color = TextMuted,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(26.dp))

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        ) {
            suggestions.forEach { prompt ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BgSurface)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .clickable { onSuggestionClick(prompt) }
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    Text(prompt, color = TextPrimary, fontSize = 14.sp)
                }
            }
        }
    }
}
INNER

echo "✅ v0.3 Pro UI files updated!"
