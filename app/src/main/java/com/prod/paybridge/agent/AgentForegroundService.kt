package com.prod.paybridge.agent

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.*
import org.json.JSONObject

class AgentForegroundService: Service() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var running = false
    
    init {
        Log.d("AgentForegroundService", "Service instance created (init block)")
    }

    private val notifReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Log.d("AgentForegroundService", "BroadcastReceiver.onReceive() called")
            Log.d("AgentForegroundService", "Intent action: ${intent?.action}")
            Log.d("AgentForegroundService", "Intent extras: ${intent?.extras?.keySet()?.joinToString()}")
            
            val pkg = intent?.getStringExtra("pkg") ?: run {
                Log.d("AgentForegroundService", "No 'pkg' extra found in intent, returning")
                return
            }
            val title = intent.getStringExtra("title") ?: ""
            val text = intent.getStringExtra("text") ?: ""
            val time = intent.getLongExtra("whenMS", 0L)

            // Only handle your packages
            if (pkg !in listOf("com.globe.gcash.android", "com.payamaya", "com.android.shell")) return

            Log.d("AgentForegroundService", "Notification received from $pkg")
            Log.d("AgentForegroundService", "Title: '$title', Text: '$text'")
            
            // Show toast for com.android.shell
            if (pkg == "com.android.shell") {
                Toast.makeText(applicationContext, pkg, Toast.LENGTH_SHORT).show()
                Log.d("AgentForegroundService", "About to call showSystemNotification for com.android.shell")
                showSystemNotification(pkg, title, text)
                return
            }
            
            // For other packages, also show system notification
            showSystemNotification(pkg, title, text)
            
            Toast.makeText(applicationContext, "Notif: $pkg", Toast.LENGTH_SHORT).show()

            val looksLikeSuccess = listOf("received", "cash in", "successful", "PHP", "ref")
                .any { token -> text.contains(token, ignoreCase = true) || title.contains(token, ignoreCase = true) }

            if (looksLikeSuccess) {
                val parsed = GcashParser.parse(text, title)

                // Send toast on main thread
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        applicationContext,
                        "Gcash push: ${parsed.amount ?: "?"} / ${parsed.ref ?: "no ref"}",
                        Toast.LENGTH_LONG
                    ).show()
                }

                // Post to backend
                val base = Prefs.getServerUrl(this@AgentForegroundService)
                if (base.isNotBlank()) {
                    val j = JSONObject()
                        .put("source", "GCASH")
                        .put("title", title)
                        .put("text", text)
                        .put("when", time)
                        .put("deviceId", Prefs.getDeviceId(this@AgentForegroundService))
                    ApiClient.postJson(Endpoints.notifications(base), j) { _, _ -> }
                }
            }
        }
    }

    // Register receiver
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startAsForeground()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(notifReceiver, IntentFilter(ACTION_NOTIF_EVENT), RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(notifReceiver, IntentFilter(ACTION_NOTIF_EVENT))
        }
    }

    // Unregister receiver
    override fun onDestroy() {
        unregisterReceiver(notifReceiver)
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("AgentForegroundService", "onStartCommand called")
        Log.d("AgentForegroundService", "Service running status: $running")
        startAsForeground()
        if (!running) {
            Log.d("AgentForegroundService", "Starting service coroutines")
            running = true
            scope.launch { loop() }
            scope.launch { watchNotifications() }
            // scope.launch { periodicVerifier() } // Disabled manual GCash check
        } else {
            Log.d("AgentForegroundService", "Service already running, skipping coroutine start")
        }
        return START_STICKY
    }



    override fun onBind(intent: Intent?): IBinder? = null



    private suspend fun watchNotifications(){
        Log.d("AgentForegroundService", "watchNotifications started")
        NotificationBus.events.collect{ evt ->

            Log.d("AgentForegroundService", "watchNotifications received pkg=${evt.pkg}, title=${evt.title}, text=${evt.text}")

            // Show toast for com.android.shell
            if (evt.pkg == "com.android.shell") {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(applicationContext, "Shell notification: ${evt.title}", Toast.LENGTH_SHORT).show()
                }

                // Use the existing notification channel and showSystemNotification method
                showSystemNotification(evt.pkg, evt.title, evt.text)

                return@collect
            }


            if (evt.pkg == "com.globe.gcash.android" || evt.pkg == "com.payamaya"){
                // Always show notification for GCash and Maya
                showSystemNotification(evt.pkg, evt.title, evt.text)
                
                val looksLikeSuccess = listOf("received", "cash in", "successful","PHP","ref")
                    .any { token -> evt.text.contains(token, ignoreCase = true) || evt.title.contains(token, ignoreCase = true)}
                val parsed = GcashParser.parse(evt.text,evt.title)

                if (looksLikeSuccess) {
                    // TODO: parse amount/reference from evt.text using Regex
                    // Example: notify backend or mark transaction DONE
                    val base = Prefs.getServerUrl(this@AgentForegroundService)
                    if (base.isNotBlank()) {
                        val j = org.json.JSONObject()
                            .put("source", "GCASH")
                            .put("title", evt.title)
                            .put("text", evt.text)
                            .put("when", evt.whenMs)
                            .put("deviceId", Prefs.getDeviceId(this@AgentForegroundService))
                        ApiClient.postJson(Endpoints.notifications(base), j) { _, _ -> }
                    }

                    android.os.Handler(android.os.Looper.getMainLooper()).post(){
                        android.widget.Toast.makeText(
                            applicationContext,
                            "Gcash push: ${parsed.amount ?: "?"} /${parsed.ref ?: "no ref"}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

        }
    }

    private suspend fun loop() {
        val ctx = applicationContext
        while (running) {
            val base = Prefs.getServerUrl(ctx)
            val device = Prefs.getDeviceId(ctx)
            if (base.isNotBlank() && device.isNotBlank()) {
                ApiClient.get(Endpoints.nextJob(base, device)) { ok, body ->
                    val job = if (ok) body?.let { Job.fromJson(it) } else null
                    if (job != null) {
                        report(base, job.id, "STARTED", null)
                        try {
                            when (job.provider to job.action) {
                                "GCASH" to "CASH_OUT" -> AutomatorService.instance?.gcashCashOut(
                                    job.account,
                                    job.amount
                                )

                                "PAYMAYA" to "CASH_OUT" -> AutomatorService.instance?.mayaCashOut(
                                    job.account,
                                    job.amount
                                )
                            }
                            report(base, job.id, "DONE", null)
                        } catch (e: Exception) {
                            report(base, job.id, "ERROR", e.message)
                        }
                    }
                }
            }
            delay(1200)
        }
    }

    private suspend fun periodicVerifier(){
        while (running){
            try{
                val result = withContext(kotlinx.coroutines.Dispatchers.Default){
                    AutomatorService.instance?.verifyGcashlatest()
                }
                result?.let {
                    val base = Prefs.getServerUrl(this@AgentForegroundService)
                    if (base.isNotBlank()){
                        val j = org.json.JSONObject()
                            .put("source", "GCASH SCRAPE")
                            .put("title", it["title"])
                            .put("amount", it["amount"])
                            .put("ref", it["amount"])
                            .put("deviceId", Prefs.getDeviceId(this@AgentForegroundService))
                            .put("ts", System.currentTimeMillis())

                        ApiClient.postJson(Endpoints.notifications(base), j) {_, _ -> }
                    }
                }
            }catch (_:Exception){ }
            kotlinx.coroutines.delay(60_000)
        }
    }

    private fun report(base: String, jobId: String, status: String, error: String?) {
        val j = JSONObject()
            .put("status", status)
            .put("error", error)
            .put("ts", System.currentTimeMillis())
        ApiClient.postJson(Endpoints.report(base, jobId), j) { _, _ -> }
    }

    private fun startAsForeground() {
        val channelId = "agent_channel"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Agent", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val n = Notification.Builder(this, channelId)
            .setContentTitle("Agent running")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .build()
        startForeground(1, n)
    }
    
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Test Notifications"
            val descriptionText = "Notifications for testing received notifications"
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel("test_notifications", name, importance).apply {
                description = descriptionText
            }
            
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun showSystemNotification(pkg: String, title: String, text: String) {
        Log.d("AgentForegroundService", "showSystemNotification called for pkg=$pkg")
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        val notificationTitle = "Paybridge Logs"
        val notificationText = when {
            pkg.isBlank() -> "Unknown notification"
            title.isBlank() && text.isBlank() -> "From: $pkg"
            title.isBlank() -> "From: $pkg - $text"
            text.isBlank() -> "From: $pkg - $title"
            else -> "From: $pkg - $title: $text"
        }
        
        Log.d("AgentForegroundService", "Creating notification: $notificationTitle - $notificationText")
        
        val notification = androidx.core.app.NotificationCompat.Builder(this, "test_notifications")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(notificationTitle)
            .setContentText(notificationText)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(notificationText))
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
            
        notificationManager.notify(2000, notification)
        Log.d("AgentForegroundService", "System notification sent with ID 2000")
    }
}


