package com.jarvis.ai

import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

data class ChatMsg(val role: String, val content: String, val provider: String? = null)

data class ProviderConfig(
    val name: String,
    val url: String,
    val apiKey: String,
    val model: String
)

object HedgingEngine {
    private const val SYSTEM_PROMPT =
        "You are J.A.R.V.I.S., a sharp, concise, loyal personal AI assistant. Keep replies clear and practical."

    suspend fun streamChat(
        providers: List<ProviderConfig>,
        history: List<ChatMsg>,
        staggerMs: Long = 4000L,
        onToken: (String) -> Unit
    ): Pair<String, String> = coroutineScope {
        require(providers.isNotEmpty()) { "Add at least one API key in Settings (⚙)." }

        val winnerIndex = AtomicInteger(-1)
        val resultDeferred = CompletableDeferred<Pair<String, String>>()
        val jobs = mutableListOf<Job>()
        val errors = mutableListOf<String>()

        fun launchProvider(idx: Int) {
            if (idx >= providers.size || resultDeferred.isCompleted) return
            val p = providers[idx]

            val job = launch(Dispatchers.IO) {
                try {
                    val fullText = callOpenAICompatStream(p, history) { token ->
                        if (winnerIndex.compareAndSet(-1, idx) || winnerIndex.get() == idx) {
                            // Cancel all losing providers once we have a winner
                            jobs.forEachIndexed { jIdx, j -> if (jIdx != idx) j.cancel() }
                            onToken(token)
                        }
                    }
                    if (winnerIndex.get() == idx && !resultDeferred.isCompleted) {
                        resultDeferred.complete(fullText to p.name)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    synchronized(errors) { errors.add("${p.name}: ${e.message}") }
                    // Fast-fail to next provider immediately
                    if (winnerIndex.get() == -1 && idx + 1 < providers.size) {
                        launchProvider(idx + 1)
                    } else if (winnerIndex.get() == -1 && errors.size >= providers.size) {
                        resultDeferred.completeExceptionally(
                            RuntimeException("All providers failed:\n${errors.joinToString("\n")}")
                        )
                    }
                }
            }
            jobs.add(job)

            // Stagger timer for backup provider
            if (idx + 1 < providers.size) {
                launch {
                    delay(staggerMs)
                    if (winnerIndex.get() == -1 && jobs.size <= idx + 1 && !resultDeferred.isCompleted) {
                        launchProvider(idx + 1)
                    }
                }
            }
        }

        launchProvider(0)
        resultDeferred.await()
    }

    private fun callOpenAICompatStream(
        p: ProviderConfig,
        history: List<ChatMsg>,
        onToken: (String) -> Unit
    ): String {
        val conn = (URL(p.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 30000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer ${p.apiKey}")
        }

        val messagesJson = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            history.forEach { put(JSONObject().put("role", it.role).put("content", it.content)) }
        }

        val payload = JSONObject()
            .put("model", p.model)
            .put("stream", true)
            .put("messages", messagesJson)

        conn.outputStream.use { it.write(payload.toString().toByteArray()) }

        if (conn.responseCode !in 200..299) {
            val err = conn.errorStream?.bufferedReader()?.readText() ?: "HTTP ${conn.responseCode}"
            conn.disconnect()
            throw RuntimeException("HTTP ${conn.responseCode}: $err")
        }

        val full = StringBuilder()
        BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val l = line ?: continue
                if (!l.startsWith("data: ")) continue
                val data = l.removePrefix("data: ").trim()
                if (data.isEmpty() || data == "[DONE]") continue
                try {
                    val delta = JSONObject(data)
                        .optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("delta")?.optString("content", "") ?: ""
                    if (delta.isNotEmpty()) {
                        full.append(delta)
                        onToken(delta)
                    }
                } catch (_: Exception) { }
            }
        }
        conn.disconnect()
        return full.toString()
    }
}
