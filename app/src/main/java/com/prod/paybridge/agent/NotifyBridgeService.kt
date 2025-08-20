package com.prod.paybridge.agent

import android.app.Notification
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import org.json.JSONObject

const val ACTION_NOTIF_EVENT = "dev.internal.paybot.NOTIF_EVENT"

class NotifyBridgeService : NotificationListenerService(){
    override fun onListenerConnected() { 
        android.util.Log.d("NotifyBridgeService", "onListenerConnected() called")
    }
    
    override fun onListenerDisconnected() {
        android.util.Log.d("NotifyBridgeService", "onListenerDisconnected() called")
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?:return
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val time = sbn.postTime
        val finalText = bigText ?: text

        android.util.Log.d("NotifyBridgeService", "onNotificationPosted: pkg=$pkg, title=$title, text=$text")

        if (pkg != "com.globe.gcash.android" && pkg != "com.payamaya" && pkg != "com.android.shell") {
            android.util.Log.d("NotifyBridgeService", "Ignoring notification from $pkg (not in target packages)")
            return
        }

        android.util.Log.d("NotifyBridgeService", "Processing notification from $pkg")
        NotificationBus.emit(NotifEvents(pkg,title,text, time))

        // Always send broadcast for toast notifications
        val intent = Intent(ACTION_NOTIF_EVENT).apply {
            putExtra("pkg", pkg)
            putExtra("title", title)
            putExtra("text", finalText)
            putExtra("whenMS", time)
        }
        android.util.Log.d("NotifyBridgeService", "Sending broadcast with action: $ACTION_NOTIF_EVENT")
        sendBroadcast(intent)

        // Send to server only if URL is configured
        val base = Prefs.getServerUrl(this)
        if (base.isBlank()) {
            android.util.Log.d("NotifyBridgeService", "Server URL is blank, not sending to server")
            return
        }

        val j = JSONObject()
            .put("pkg", pkg)
            .put("title", title)
            .put("text", text)
            .put("when", finalText)
            .put("deviceId", Prefs.getDeviceId(this))

        ApiClient.postJson(Endpoints.notifications(base),j) {_, _ ->}
    }
}