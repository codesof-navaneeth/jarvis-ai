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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF050A14), Color(0xFF0A1426), Color(0xFF040810))
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .systemBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "J.A.R.V.I.S.",
                    color = Color(0xFF38BDF8),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "HEDGED CORE v0.2 // GROQ -> OPENROUTER",
                    color = Color(0xFF64748B),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
                    .clickable { showSettings = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text("⚙ KEYS", color = Color(0xFF38BDF8), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Chat Stream
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { msg ->
                val isUser = msg.role == "user"
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isUser) Color(0xFF0284C7).copy(alpha = 0.35f)
                                else Color.White.copy(alpha = 0.07f)
                            )
                            .border(
                                1.dp,
                                if (isUser) Color(0xFF38BDF8).copy(alpha = 0.4f)
                                else Color.White.copy(alpha = 0.14f),
                                RoundedCornerShape(16.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Text(msg.content, color = Color(0xFFF1F5F9), fontSize = 14.sp)
                        if (msg.provider != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "↳ ${msg.provider}",
                                color = Color(0xFF34D399),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask JARVIS...", color = Color(0xFF64748B)) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.weight(1f),
                maxLines = 3
            )
            Button(
                enabled = !isStreaming && inputText.isNotBlank(),
                onClick = {
                    val prompt = inputText.trim()
                    inputText = ""
                    val pool = buildList {
                        if (groqKey.isNotBlank()) add(
                            ProviderConfig("groq", "https://api.groq.com/openai/v1/chat/completions", groqKey.trim(), "openai/gpt-oss-20b")
                        )
                        if (openRouterKey.isNotBlank()) add(
                            ProviderConfig("openrouter", "https://openrouter.ai/api/v1/chat/completions", openRouterKey.trim(), "openrouter/free")
                        )
                    }
                    messages.add(ChatMsg("user", prompt))
                    val replyIdx = messages.size
                    messages.add(ChatMsg("assistant", "..."))
                    isStreaming = true

                    scope.launch {
                        listState.animateScrollToItem(messages.lastIndex)
                        try {
                            var streamed = ""
                            val (finalText, winner) = HedgingEngine.streamChat(
                                providers = pool,
                                history = messages.dropLast(1)
                            ) { token ->
                                streamed += token
                                launch(Dispatchers.Main) {
                                    messages[replyIdx] = ChatMsg("assistant", streamed)
                                }
                            }
                            withContext(Dispatchers.Main) {
                                messages[replyIdx] = ChatMsg("assistant", finalText, winner)
                            }
                        } catch (e: Exception) {
                            withContext(Dispatchers.Main) {
                                messages[replyIdx] = ChatMsg("assistant", "⚠️ ${e.message}")
                            }
                        } finally {
                            isStreaming = false
                            listState.animateScrollToItem(messages.lastIndex)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
            ) {
                Text(if (isStreaming) "..." else "SEND", color = Color.White, fontSize = 12.sp)
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF0F172A),
            title = { Text("API Keys (Saved Locally)", color = Color(0xFF38BDF8)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = groqKey,
                        onValueChange = { groqKey = it },
                        label = { Text("Groq Key (gsk_...)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = openRouterKey,
                        onValueChange = { openRouterKey = it },
                        label = { Text("OpenRouter Key (sk-or-...)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    prefs.edit()
                        .putString("groq_key", groqKey.trim())
                        .putString("or_key", openRouterKey.trim())
                        .apply()
                    showSettings = false
                }) { Text("Save") }
            }
        )
    }
}
