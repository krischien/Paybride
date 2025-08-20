package com.prod.paybridge

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.prod.paybridge.agent.ACTION_NOTIF_EVENT
import com.prod.paybridge.agent.AgentForegroundService
import com.prod.paybridge.agent.AutomatorService
import com.prod.paybridge.agent.Prefs
import com.prod.paybridge.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var vb: ActivityMainBinding
    private val NOTIFICATION_PERMISSION_REQUEST_CODE = 1001

    private val notifReceiver = object : BroadcastReceiver(){
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.getStringExtra("pkg")
            val title = intent?.getStringExtra("title")
            val text = intent?.getStringExtra("text")
            val whenMs = intent?.getLongExtra("whenMS",0L)

            showToast("📩 [$pkg] $title - $text")
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(ACTION_NOTIF_EVENT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(notifReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(notifReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(notifReceiver)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vb = ActivityMainBinding.inflate(layoutInflater)
        setContentView(vb.root)
        
        // Request notification permission
        requestNotificationPermission()

        vb.inputServer.setText(Prefs.getServerUrl(this))
        vb.inputDeviceID.setText(Prefs.getDeviceId(this))

        vb.btnSave.setOnClickListener{
            Prefs.setServerUrl(this, vb.inputServer.text.toString().trim())
            Prefs.setDeviceId(this, vb.inputDeviceID.text.toString().trim())
            startAgent()
            vb.statustext.text = "Status: Agent started"
            Toast.makeText(
                applicationContext,
                "start",
                Toast.LENGTH_SHORT
            ).show()
        }

        vb.btnOpenAccess.setOnClickListener {
            startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        vb.btnOpennotif.setOnClickListener{
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }

       
    }

    private fun startAgent() {
        android.util.Log.d("MainActivity", "startAgent() called")
        
        // Always try to stop the service first, then start it
        android.util.Log.d("MainActivity", "Stopping any existing AgentForegroundService")
        val stopIntent = Intent(this, AgentForegroundService::class.java)
        stopService(stopIntent)
        
        // Small delay to ensure service stops
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            android.util.Log.d("MainActivity", "Starting AgentForegroundService")
            val startIntent = Intent(this, AgentForegroundService::class.java)
            startForegroundService(startIntent)
        }, 500)
    }

    private fun isServiceRunning(svc:Class<*>): Boolean {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val runningServices = am.getRunningServices(Integer.MAX_VALUE)
        for (service in runningServices) {
            if (svc.name == service.service.className) {
                android.util.Log.d("MainActivity", "Service ${svc.name} found running")
                return true
            }
        }
        android.util.Log.d("MainActivity", "Service ${svc.name} not found in running services")
        return false
    }

    private fun showToast (msg: String){
        Toast.makeText(this, msg,Toast.LENGTH_SHORT).show()
    }
    
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) 
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_REQUEST_CODE
                )
            }
        }
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            NOTIFICATION_PERMISSION_REQUEST_CODE -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    showToast("Notification permission granted!")
                } else {
                    showToast("Notification permission denied. Please enable manually in Settings.")
                }
            }
        }
    }

}