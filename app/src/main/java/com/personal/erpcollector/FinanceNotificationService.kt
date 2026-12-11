package com.personal.erpcollector

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class FinanceNotificationService : NotificationListenerService() {

    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return

        if (pkg == packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        if (!PrefsManager.isTargetPackage(applicationContext, pkg)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val body = when {
            bigText.isNotBlank() -> bigText
            normalText.isNotBlank() -> normalText
            else -> subText
        }

        if (title.isBlank() && body.isBlank()) return

        // Suppress duplicate OS updates within 5 seconds
        val now = System.currentTimeMillis()
        val fingerprint = "$pkg|$title|$body"
        val prevTime = recentFingerprints[fingerprint]
        if (prevTime != null && (now - prevTime) < 5_000L) {
            return
        }
        recentFingerprints[fingerprint] = now
        if (recentFingerprints.size > 60) {
            recentFingerprints.entries.removeIf { now - it.value > 60_000L }
        }

        val payload = JSONObject().apply {
            put("secret", PrefsManager.getSecretKey(applicationContext))
            put("packageName", pkg)
            put("title", title)
            put("text", body)
            put("timestamp", sbn.postTime.takeIf { it > 0 } ?: now)
        }

        PrefsManager.enqueuePayload(applicationContext, payload)
        UploadWorker.schedule(applicationContext)
    }
}
