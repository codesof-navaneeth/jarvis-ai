package com.jarvis.ai

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.app.SearchManager
import android.media.AudioManager
import android.provider.AlarmClock
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import java.net.HttpURLConnection
import java.net.URL
import android.view.KeyEvent
import java.net.URLEncoder

data class ActionResult(
    val cleanedText: String,
    val executed: List<String>
)

object ActionEngine {
    private val ACTION_REGEX = Regex("\\[ACTION:\\s*([^\\]]+)\\]", RegexOption.IGNORE_CASE)
    private val STREAM_HIDE_REGEX = Regex("\\[ACTION:[^\\]]*\\]?", RegexOption.IGNORE_CASE)

    fun stripPartialTags(text: String): String {
        return text.replace(STREAM_HIDE_REGEX, "").trimEnd()
    }

    fun parseAndExecute(context: Context, rawText: String): ActionResult {
        val matches = ACTION_REGEX.findAll(rawText).toList()
        val cleaned = rawText.replace(ACTION_REGEX, "").trim()
        if (matches.isEmpty()) return ActionResult(cleaned, emptyList())

        val results = mutableListOf<String>()
        for (match in matches) {
            val parts = match.groupValues[1].split("|").map { it.trim() }
            if (parts.isEmpty()) continue
            val type = parts[0].uppercase()
            val arg1 = parts.getOrNull(1).orEmpty()
            val arg2 = parts.getOrNull(2).orEmpty()

            val outcome = try {
                when (type) {
                    "OPEN_APP" -> openApp(context, arg1)
                    "SET_ALARM" -> setAlarm(context, arg1, arg2)
                    "SET_TIMER" -> setTimer(context, arg1, arg2)
                    "FLASHLIGHT" -> setFlashlight(context, arg1)
                    "OPEN_URL" -> openUrl(context, arg1)
                    "SEARCH_WEB" -> searchWeb(context, arg1)
                    "SEARCH_YOUTUBE" -> searchYouTube(context, arg1)
                    "BATTERY" -> getBatteryStatus(context)
                    "MEDIA_CONTROL" -> mediaControl(context, arg1)
                    "PLAY_MUSIC" -> playMusic(context, arg1, arg2)
                    "PLAY_YOUTUBE" -> playYouTube(context, arg1)
                    "OPEN_NOTIF_SETTINGS" -> openNotificationSettings(context)
                    "OPEN_ACCESSIBILITY_SETTINGS" -> openAccessibilitySettings(context)
                    else -> "Unknown action: $type"
                }
            } catch (e: Exception) {
                "Failed ($type): ${e.message ?: "error"}"
            }
            results.add(outcome)
        }
        return ActionResult(cleaned, results)
    }

    private fun openApp(context: Context, query: String): String {
        val target = query.trim().lowercase()
        if (target.isEmpty()) return "No app name given"

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val bestMatch = apps.firstOrNull {
            it.loadLabel(pm).toString().equals(target, ignoreCase = true)
        } ?: apps.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(target)
        } ?: return "App not found: $query"

        val pkg = bestMatch.activityInfo.packageName
        val label = bestMatch.loadLabel(pm).toString()
        val launchIntent = pm.getLaunchIntentForPackage(pkg)
            ?: return "Cannot launch $label"
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
        return "Opened $label"
    }

    private fun setAlarm(context: Context, timeStr: String, label: String): String {
        val parts = timeStr.split(":")
        val hour = parts.getOrNull(0)?.trim()?.toIntOrNull()
        val minute = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        if (hour == null || hour !in 0..23 || minute !in 0..59) {
            return "Invalid alarm time: $timeStr"
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val formatted = String.format("%02d:%02d", hour, minute)
        return if (label.isNotBlank()) "Alarm set: $formatted ($label)" else "Alarm set: $formatted"
    }

    private fun setTimer(context: Context, secondsStr: String, label: String): String {
        val seconds = secondsStr.filter { it.isDigit() }.toIntOrNull()
        if (seconds == null || seconds <= 0) return "Invalid timer duration"

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val mins = seconds / 60
        val rem = seconds % 60
        val dur = if (mins > 0 && rem > 0) "${mins}m ${rem}s" else if (mins > 0) "${mins}m" else "${rem}s"
        return if (label.isNotBlank()) "Timer started: $dur ($label)" else "Timer started: $dur"
    }

    private fun setFlashlight(context: Context, state: String): String {
        val turnOn = state.equals("on", ignoreCase = true) || state.equals("true", ignoreCase = true)
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "No flashlight available"

        cm.setTorchMode(cameraId, turnOn)
        return if (turnOn) "Flashlight turned ON" else "Flashlight turned OFF"
    }

    private fun openUrl(context: Context, rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "No URL provided"
        val url = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened $trimmed"
    }

    private fun searchWeb(context: Context, query: String): String {
        if (query.isBlank()) return "Empty search query"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://" + "www.google.com/search?q=$encoded"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Searched web: $query"
    }

    private fun searchYouTube(context: Context, query: String): String {
        if (query.isBlank()) return "Empty YouTube query"
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://" + "www.youtube.com/results?search_query=$encoded"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened YouTube: $query"
    }

    private fun getBatteryStatus(context: Context): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        return if (pct >= 0) {
            "Battery: $pct%${if (charging) " (Charging)" else ""}"
        } else {
            "Battery status unavailable"
        }
    }

    private fun mediaControl(context: Context, command: String): String {
        JarvisNotificationService.controlMedia(context, command)?.let { return it }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val keyCode = when (command.trim().lowercase()) {
            "play", "resume", "start" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause", "stop" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip", "forward" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            else -> return "Unknown media command: $command"
        }
        val now = android.os.SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return "Media: ${command.trim().uppercase()}"
    }

    private fun resolveMusicPackage(appHint: String): String? {
        val h = appHint.trim().lowercase()
        return when {
            h.contains("apple") -> "com.apple.android.music"
            h.contains("spotify") -> "com.spotify.music"
            h.contains("youtube music") || h.contains("yt music") -> "com.google.android.apps.youtube.music"
            h.contains("youtube") -> "com.google.android.youtube"
            else -> null
        }
    }

    private fun playMusic(context: Context, query: String, appHint: String = ""): String {
        val q = query.trim()
        val pkg = resolveMusicPackage(appHint)
        JarvisAccessibilityService.requestAutoPlay(pkg, if (q.isEmpty()) null else q)

        // Resume immediately if no specific song was requested
        if (q.isEmpty()) {
            if (pkg != null) {
                val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    Handler(Looper.getMainLooper()).postDelayed({
                        mediaControl(context, "play")
                    }, 1500)
                    return "Resuming ${appHint.ifBlank { "music" }}"
                }
            }
            return mediaControl(context, "play")
        }

        // Try direct MediaController search-and-play if a session is active
        if (JarvisNotificationService.playFromSearch(context, q, pkg)) {
            return "Playing: $q${if (appHint.isNotBlank()) " ($appHint)" else ""}"
        }

        // Fallback to MEDIA_PLAY_FROM_SEARCH intent with audio focus
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
            putExtra(SearchManager.QUERY, q)
            if (pkg != null) setPackage(pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            "Playing: $q${if (appHint.isNotBlank()) " ($appHint)" else ""}"
        } catch (_: Exception) {
            if (pkg != null) {
                // Retry without package lock
                val generic = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                    putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                    putExtra(SearchManager.QUERY, q)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(generic)
                    "Playing: $q"
                } catch (_: Exception) {
                    playYouTube(context, q)
                }
            } else {
                playYouTube(context, q)
            }
        }
    }

    private fun playYouTube(context: Context, query: String): String {
        val q = query.trim()
        if (q.isEmpty()) return openApp(context, "YouTube")
        JarvisAccessibilityService.requestAutoPlay("com.google.android.youtube", q)
        Thread {
            var videoId: String? = null
            try {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val searchUrl = "https://" + "www.youtube.com/results?search_query=$encoded"
                val conn = (URL(searchUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    setRequestProperty("Cookie", "SOCS=CAI")
                }
                val html = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                videoId = Regex("\"videoRenderer\":\\{\"videoId\":\"([a-zA-Z0-9_-]{11})\"").find(html)?.groupValues?.get(1)
                    ?: Regex("\"videoId\":\"([a-zA-Z0-9_-]{11})\"").find(html)?.groupValues?.get(1)
            } catch (_: Exception) { }

            Handler(Looper.getMainLooper()).post {
                val launched = if (videoId != null) {
                    try {
                        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId")).apply {
                            setPackage("com.google.android.youtube")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(appIntent)
                        true
                    } catch (_: Exception) {
                        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://" + "www.youtube.com/watch?v=$videoId")).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(webIntent)
                        true
                    }
                } else false

                if (!launched) {
                    try {
                        val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                            setPackage("com.google.android.youtube")
                            putExtra(SearchManager.QUERY, q)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(playIntent)
                    } catch (_: Exception) {
                        searchYouTube(context, q)
                    }
                }
            }
        }.start()
        return "Playing YouTube: $q"
    }

    private fun openNotificationSettings(context: Context): String {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened Notification Access settings"
    }

    private fun openAccessibilitySettings(context: Context): String {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return "Opened Accessibility settings"
    }
}
