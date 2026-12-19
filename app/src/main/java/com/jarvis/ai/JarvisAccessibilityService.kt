package com.jarvis.ai

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

class JarvisAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (System.currentTimeMillis() < pendingExpiryMs) {
                if (!tryFulfillPending()) {
                    handler.postDelayed(this, 600)
                }
            } else {
                clearPending()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (System.currentTimeMillis() >= pendingExpiryMs) return
        val target = pendingTargetPkg
        val evPkg = event?.packageName?.toString()
        if (target != null && evPkg != null && evPkg != target) return
        if (tryFulfillPending()) {
            handler.removeCallbacks(pollRunnable)
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        instance = null
        super.onDestroy()
    }

    private fun startPolling() {
        handler.removeCallbacks(pollRunnable)
        handler.postDelayed(pollRunnable, 400)
    }

    private fun tryFulfillPending(): Boolean {
        val now = System.currentTimeMillis()
        if (now >= pendingExpiryMs) {
            clearPending()
            return true
        }

        val targetPkg = pendingTargetPkg
        val query = pendingQuery?.trim()?.lowercase()
        val elapsed = now - pendingStartMs

        val roots = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { w ->
                w.root?.let { roots.add(it) }
            }
        } catch (_: Exception) { }
        rootInActiveWindow?.let { active ->
            if (roots.none { it.windowId == active.windowId }) roots.add(active)
        }

        val matchingRoots = if (targetPkg != null) {
            roots.filter { it.packageName?.toString() == targetPkg }
        } else {
            roots.filter { it.packageName?.toString() != packageName }
        }

        if (matchingRoots.isEmpty()) return false

        // 1. If we're only resuming (no query) and a Pause button is already visible, it's already playing.
        if (query.isNullOrEmpty() && elapsed > 1200) {
            for (root in matchingRoots) {
                if (findNode(root) { isPauseButton(it) } != null) {
                    clearPending()
                    return true
                }
            }
        }

        // 2. Look for a Play button (works for Apple Music, Spotify, YouTube Music, YouTube)
        for (root in matchingRoots) {
            val playNode = findNode(root) { isPlayButton(it) }
            if (playNode != null && clickNodeOrParent(playNode)) {
                clearPending()
                return true
            }
        }

        // 3. If searching for a specific song/video and no Play button appeared yet, tap the first matching result
        if (!query.isNullOrEmpty() && elapsed > 1800) {
            val keywords = query.split(" ").filter { it.length >= 2 }
            for (root in matchingRoots) {
                val resultNode = findNode(root) { node ->
                    if (node.className?.toString()?.contains("EditText") == true) return@findNode false
                    val text = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
                    if (text.isBlank() || text.length < 3) return@findNode false
                    val matchesQuery = keywords.isNotEmpty() && keywords.all { text.contains(it) }
                    matchesQuery && hasClickableParent(node)
                }
                if (resultNode != null && clickNodeOrParent(resultNode)) {
                    clearPending()
                    return true
                }
            }
        }

        return false
    }

    private fun isPlayButton(node: AccessibilityNodeInfo): Boolean {
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val id = node.viewIdResourceName?.lowercase().orEmpty()

        val exactMatches = setOf("play", "play video", "play song", "play audio", "resume", "play/pause")
        if (desc in exactMatches || text in exactMatches) return true

        if ((id.contains("play_pause") || id.contains("play_button")) &&
            !desc.contains("pause") && !text.contains("pause")
        ) {
            return true
        }
        return false
    }

    private fun isPauseButton(node: AccessibilityNodeInfo): Boolean {
        val desc = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        return desc == "pause" || desc == "pause video" || desc == "pause song" || text == "pause"
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400) {
            val current = queue.removeFirst()
            visited++
            if (predicate(current)) return current
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun hasClickableParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable) return true
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable && cur.isEnabled) {
                return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            cur = cur.parent
            depth++
        }
        return false
    }

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null

        @Volatile
        private var pendingTargetPkg: String? = null

        @Volatile
        private var pendingQuery: String? = null

        @Volatile
        private var pendingStartMs: Long = 0L

        @Volatile
        private var pendingExpiryMs: Long = 0L

        fun isEnabled(): Boolean = instance != null

        fun requestAutoPlay(targetPackage: String?, query: String? = null, timeoutMs: Long = 8000L) {
            val now = System.currentTimeMillis()
            pendingTargetPkg = targetPackage
            pendingQuery = query
            pendingStartMs = now
            pendingExpiryMs = now + timeoutMs
            instance?.startPolling()
        }

        fun clearPending() {
            pendingTargetPkg = null
            pendingQuery = null
            pendingExpiryMs = 0L
        }
    }
}
