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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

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
    var showHistory by remember { mutableStateOf(false) }

    val savedSessions = remember {
        mutableStateListOf<ChatSession>().apply { addAll(ChatStorage.loadSessions(context)) }
    }
    var currentSessionId by remember {
        mutableStateOf(savedSessions.firstOrNull()?.id ?: UUID.randomUUID().toString())
    }
    val messages = remember {
        mutableStateListOf<ChatMsg>().apply {
            savedSessions.firstOrNull()?.messages?.let { addAll(it) }
        }
    }

    var inputText by remember { mutableStateOf("") }
    var isStreaming by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var streamGeneration by remember { mutableStateOf(0) }
    var isListening by remember { mutableStateOf(false) }
    var ttsEnabled by remember { mutableStateOf(true) }
    val onVoiceFinal = remember { mutableStateOf<(String) -> Unit>({}) }

    val voiceManager = remember {
        VoiceManager(
            context = context,
            onPartial = { inputText = it },
            onFinal = { spoken -> onVoiceFinal.value(spoken) },
            onListeningChanged = { isListening = it },
            onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
        )
    }

    DisposableEffect(Unit) {
        onDispose { voiceManager.destroy() }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voiceManager.startListening()
        else Toast.makeText(context, "Microphone permission required for Voice Mode", Toast.LENGTH_SHORT).show()
    }

    fun persistCurrentChat() {
        val snapshot = messages.toList()
        if (snapshot.isEmpty()) return
        val firstUser = snapshot.firstOrNull { it.role == "user" }?.content?.take(42) ?: "New Chat"
        val updated = ChatSession(
            id = currentSessionId,
            title = firstUser,
            updatedAt = System.currentTimeMillis(),
            messages = snapshot
        )
        val idx = savedSessions.indexOfFirst { it.id == currentSessionId }
        if (idx >= 0) savedSessions[idx] = updated else savedSessions.add(0, updated)
        savedSessions.sortByDescending { it.updatedAt }
        ChatStorage.saveSessions(context, savedSessions.toList())
    }

    fun cancelActiveStream() {
        streamGeneration++
        activeJob?.cancel()
        activeJob = null
        isStreaming = false
        voiceManager.stopSpeaking()
    }

    fun startNewChat() {
        cancelActiveStream()
        persistCurrentChat()
        currentSessionId = UUID.randomUUID().toString()
        messages.clear()
        inputText = ""
    }

    fun openSession(session: ChatSession) {
        cancelActiveStream()
        persistCurrentChat()
        currentSessionId = session.id
        messages.clear()
        messages.addAll(session.messages)
        showHistory = false
    }

    fun deleteSession(session: ChatSession) {
        savedSessions.removeAll { it.id == session.id }
        ChatStorage.saveSessions(context, savedSessions.toList())
        if (session.id == currentSessionId) {
            cancelActiveStream()
            currentSessionId = UUID.randomUUID().toString()
            messages.clear()
        }
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || isStreaming) return
        voiceManager.stopSpeaking()
        if (isListening) voiceManager.stopListening()
        inputText = ""

        val groqUrl = "https://" + "api.groq.com/openai/v1/chat/completions"
        val orUrl = "https://" + "openrouter.ai/api/v1/chat/completions"

        val pool = buildList {
            if (groqKey.isNotBlank()) add(
                ProviderConfig("groq", groqUrl, groqKey.trim(), "llama-3.3-70b-versatile")
            )
            if (openRouterKey.isNotBlank()) add(
                ProviderConfig("openrouter", orUrl, openRouterKey.trim(), "openrouter/free")
            )
        }

        messages.add(ChatMsg("user", prompt))
        val replyIdx = messages.size
        messages.add(ChatMsg("assistant", ""))
        persistCurrentChat()

        isStreaming = true
        val myGen = ++streamGeneration

        activeJob = scope.launch {
            if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
            try {
                var streamed = ""
                val (finalText, winner) = HedgingEngine.streamChat(
                    providers = pool,
                    history = messages.dropLast(1)
                ) { token ->
                    if (streamGeneration != myGen) return@streamChat
                    streamed += token
                    val visible = ActionEngine.stripPartialTags(streamed)
                    launch(Dispatchers.Main) {
                        if (streamGeneration == myGen && replyIdx < messages.size) {
                            messages[replyIdx] = ChatMsg("assistant", visible)
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    if (streamGeneration == myGen && replyIdx < messages.size) {
                        val actionResult = ActionEngine.parseAndExecute(context, finalText)
                        val display = actionResult.cleanedText.ifBlank { "Done." }
                        messages[replyIdx] = ChatMsg("assistant", display, winner, actionResult.executed)
                        if (ttsEnabled) voiceManager.speak(display)
                        persistCurrentChat()
                    }
                }
            } catch (_: CancellationException) {
                withContext(Dispatchers.Main) {
                    if (streamGeneration == myGen && replyIdx < messages.size && messages[replyIdx].content.isBlank()) {
                        messages[replyIdx] = ChatMsg("assistant", "_Generation stopped._")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (streamGeneration == myGen && replyIdx < messages.size) {
                        messages[replyIdx] = ChatMsg("assistant", "**Error:** ${e.message}")
                        persistCurrentChat()
                    }
                }
            } finally {
                if (streamGeneration == myGen) {
                    isStreaming = false
                    activeJob = null
                    if (messages.isNotEmpty()) {
                        listState.animateScrollToItem(messages.lastIndex)
                    }
                }
            }
        }
    }

    SideEffect { onVoiceFinal.value = { sendMessage(it) } }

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
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                            text = if (groqKey.isNotBlank() && openRouterKey.isNotBlank()) "v0.5 • Voice & Actions"
                            else if (groqKey.isNotBlank()) "Groq • Actions Enabled"
                            else if (openRouterKey.isNotBlank()) "OpenRouter • Actions Enabled"
                            else "Add API keys to start",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeaderIconButton(
                        icon = if (ttsEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                        label = if (ttsEnabled) "Voice" else "Muted",
                        onClick = {
                            ttsEnabled = !ttsEnabled
                            if (!ttsEnabled) voiceManager.stopSpeaking()
                        }
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.History,
                        label = "Chats",
                        onClick = { showHistory = true }
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Add,
                        label = "New",
                        onClick = { startNewChat() }
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Key,
                        label = "Keys",
                        onClick = { showSettings = true }
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle, thickness = 1.dp)

            // Main Content Area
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
                            Text("Ask or command J.A.R.V.I.S...", color = TextMuted, fontSize = 15.sp)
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

                    Box(
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (isListening) Color(0xFFEF4444).copy(alpha = 0.25f)
                                else Color.White.copy(alpha = 0.06f)
                            )
                            .border(
                                1.dp,
                                if (isListening) Color(0xFFEF4444) else Color.Transparent,
                                CircleShape
                            )
                            .clickable(enabled = !isStreaming) {
                                if (isListening) {
                                    voiceManager.stopListening()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) voiceManager.startListening()
                                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Voice input",
                            tint = if (isListening) Color(0xFFF87171) else TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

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
                                    cancelActiveStream()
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

    // Local Chat History Dialog
    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            containerColor = BgSurface,
            titleContentColor = TextPrimary,
            title = { Text("Saved Chats", fontWeight = FontWeight.SemiBold, fontSize = 18.sp) },
            text = {
                if (savedSessions.isEmpty()) {
                    Text("No saved conversations yet.", color = TextMuted, fontSize = 13.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedSessions, key = { it.id }) { session ->
                            val isCurrent = session.id == currentSessionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isCurrent) Color(0xFF222834) else Color(0xFF12161E))
                                    .border(
                                        1.dp,
                                        if (isCurrent) Color(0xFF7C9CFF).copy(alpha = 0.5f) else BorderSubtle,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { openSession(session) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${session.messages.size} messages",
                                        color = TextMuted,
                                        fontSize = 11.sp
                                    )
                                }
                                IconButton(
                                    onClick = { deleteSession(session) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete chat",
                                        tint = TextMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistory = false }) {
                    Text("Close", color = Color(0xFF7C9CFF))
                }
            }
        )
    }

    // API Keys Dialog
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = BgSurface,
            titleContentColor = TextPrimary,
            title = { Text("API Keys", fontWeight = FontWeight.SemiBold, fontSize = 18.sp) },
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
                Text(text = "Thinking...", color = TextMuted, fontSize = 14.sp)
            } else {
                MarkdownText(markdown = msg.content, textColor = TextPrimary)
            }

            if (msg.actions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    msg.actions.forEach { action ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF7C9CFF).copy(alpha = 0.12f))
                                .border(1.dp, Color(0xFF7C9CFF).copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = Color(0xFF5EEAD4),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = action,
                                color = Color(0xFFE2E8F0),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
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
        "Check my battery",
        "Set a 5 minute timer",
        "Open YouTube"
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
            text = "Device automation & hedged intelligence ready.",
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
