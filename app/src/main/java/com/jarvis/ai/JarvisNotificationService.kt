package com.jarvis.ai

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService

class JarvisNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: JarvisNotificationService? = null

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return flat.split(":").any {
                ComponentName.unflattenFromString(it)?.packageName == context.packageName
            }
        }

        fun getNowPlaying(context: Context): String? {
            if (!isEnabled(context)) return null
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(context, JarvisNotificationService::class.java)
                val controllers = msm.getActiveSessions(cn)
                val active = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                } ?: controllers.firstOrNull() ?: return null

                val meta = active.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                val state = if (active.playbackState?.state == PlaybackState.STATE_PLAYING) "Playing" else "Paused"
                val app = active.packageName.substringAfterLast(".")

                if (title.isNullOrBlank()) "$state in $app"
                else if (artist.isNullOrBlank()) "$state: \"$title\" ($app)"
                else "$state: \"$title\" by $artist ($app)"
            } catch (_: Exception) {
                null
            }
        }

        fun controlMedia(context: Context, command: String): String? {
            if (!isEnabled(context)) return null
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(context, JarvisNotificationService::class.java)
                val controllers = msm.getActiveSessions(cn)
                val target = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                } ?: controllers.firstOrNull() ?: return null

                val controls = target.transportControls
                val cmd = command.trim().lowercase()
                when (cmd) {
                    "play", "resume", "start" -> controls.play()
                    "pause", "stop" -> controls.pause()
                    "next", "skip", "forward" -> controls.skipToNext()
                    "previous", "prev", "back" -> controls.skipToPrevious()
                    "toggle" -> {
                        if (target.playbackState?.state == PlaybackState.STATE_PLAYING) controls.pause()
                        else controls.play()
                    }
                    else -> return null
                }
                val app = target.packageName.substringAfterLast(".")
                "Media (${app}): ${cmd.uppercase()}"
            } catch (_: Exception) {
                null
            }
        }

        fun playFromSearch(context: Context, query: String, targetPackage: String? = null): Boolean {
            if (!isEnabled(context)) return false
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val cn = ComponentName(context, JarvisNotificationService::class.java)
                val controllers = msm.getActiveSessions(cn)
                val target = if (targetPackage != null) {
                    controllers.firstOrNull { it.packageName == targetPackage }
                } else {
                    controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                        ?: controllers.firstOrNull()
                } ?: return false
                target.transportControls.playFromSearch(query, null)
                true
            } catch (_: Exception) {
                false
            }
        }

        fun getRecentNotifications(limit: Int = 6): List<String> {
            val svc = instance ?: return emptyList()
            return try {
                svc.activeNotifications
                    .orEmpty()
                    .filter { !it.isOngoing && it.packageName != svc.packageName }
                    .sortedByDescending { it.postTime }
                    .take(limit)
                    .mapNotNull { sbn ->
                        val extras = sbn.notification.extras
                        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
                        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                        val app = sbn.packageName.substringAfterLast(".")
                        if (title.isNullOrBlank() && text.isNullOrBlank()) null
                        else "[$app] ${title.orEmpty()}: ${text.orEmpty()}".take(120)
                    }
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun getLiveContextSummary(): String {
            val svc = instance ?: return "Notification/media access: NOT enabled yet."
            val parts = mutableListOf<String>()
            getNowPlaying(svc)?.let { parts.add("Now playing: $it") }
            val notifs = getRecentNotifications(5)
            if (notifs.isNotEmpty()) {
                parts.add("Recent notifications:\n" + notifs.joinToString("\n") { "- $it" })
            } else {
                parts.add("Recent notifications: none.")
            }
            return parts.joinToString("\n")
        }
    }
}
