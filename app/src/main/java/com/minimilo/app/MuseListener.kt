package com.minimilo.app

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MuseListener : NotificationListenerService() {
    companion object {
        fun granted(c: Context): Boolean {
            val component = ComponentName(c, MuseListener::class.java)
            if (Build.VERSION.SDK_INT >= 27)
                return c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component)
            return Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")
                ?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
        }

        /** Prefer a complete expanded message. MessagingStyle history is keyed by its original timestamp. */
        fun extract(n: Notification, posted: Long): List<Pair<String, Long>> {
            val e = n.extras ?: return emptyList()
            val expanded = tagged(e.getCharSequence(Notification.EXTRA_BIG_TEXT))
            val short = tagged(e.getCharSequence(Notification.EXTRA_TEXT))
            val rows = e.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty()
            val messages = rows.mapNotNull { row ->
                val b = row as? Bundle ?: return@mapNotNull null
                val value = tagged(b.getCharSequence("text")) ?: return@mapNotNull null
                val stamp = b.getLong("time", posted)
                if (stamp < posted - 30_000L && row !== rows.lastOrNull()) null else value to stamp
            }.toMutableList()
            if (messages.isEmpty()) return listOfNotNull((expanded ?: short)?.let { it to posted })
            // A collapsed preview can be shorter than the actual latest message.
            val current = messages.last()
            if (expanded != null && expanded.startsWith(current.first.trimEnd('…', '.'))) {
                messages[messages.lastIndex] = expanded to current.second
            } else if (expanded != null && messages.none { expanded.startsWith(it.first) || it.first.startsWith(expanded.trimEnd('…', '.')) }) {
                messages.add(expanded to posted)
            }
            return messages
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val app = application as Milo
        if (app.mode == GMAIL) {
            if (sbn.packageName == GMAIL_PACKAGE || sbn.packageName == app.source) {
                runCatching { app.gmail.notification(sbn.packageName, sbn.notification, sbn.key, sbn.postTime) }
            }
            return
        }
        if (app.mode.isEmpty() || sbn.packageName == packageName || !app.settings.getBoolean("capture", true)) return
        if (sbn.packageName != app.source) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        try {
            for ((line, stamp) in extract(n, sbn.postTime)) {
                val local = app.mode == TOY
                if (app.mail.queue(line, local, true, "${sbn.key}:$stamp") && local) app.newSpeech()
            }
        } catch (_: RuntimeException) { app.lastShare = "Could not read a Muse reply. Paste it manually." }
    }
}
