package com.jarvis.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<ChatMsg> = emptyList()
)

object ChatStorage {
    private const val FILE_NAME = "jarvis_chats.json"

    fun loadSessions(context: Context): List<ChatSession> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                val msgs = List(msgsArr.length()) { j ->
                    val m = msgsArr.getJSONObject(j)
                    val actArr = m.optJSONArray("actions")
                    val acts = if (actArr != null) {
                        List(actArr.length()) { k -> actArr.optString(k, "") }.filter { it.isNotBlank() }
                    } else emptyList()
                    ChatMsg(
                        role = m.optString("role", "user"),
                        content = m.optString("content", ""),
                        provider = m.optString("provider", "").ifBlank { null },
                        actions = acts
                    )
                }
                ChatSession(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    title = obj.optString("title", "Chat"),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    messages = msgs
                )
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSessions(context: Context, sessions: List<ChatSession>) {
        try {
            val arr = JSONArray()
            sessions.sortedByDescending { it.updatedAt }.take(40).forEach { s ->
                val msgsArr = JSONArray()
                s.messages.forEach { m ->
                    val actArr = JSONArray()
                    m.actions.forEach { actArr.put(it) }
                    msgsArr.put(
                        JSONObject()
                            .put("role", m.role)
                            .put("content", m.content)
                            .put("provider", m.provider ?: "")
                            .put("actions", actArr)
                    )
                }
                arr.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("title", s.title)
                        .put("updatedAt", s.updatedAt)
                        .put("messages", msgsArr)
                )
            }
            File(context.filesDir, FILE_NAME).writeText(arr.toString())
        } catch (_: Exception) { }
    }
}
