package com.manish.launcher

import android.app.*
import android.content.*
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.*

class LockService : Service() {
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            Info.update(c)
            if (i.action != Intent.ACTION_SCREEN_OFF) return
            Info.fetch(applicationContext)
            val inCall = (getSystemService(AUDIO_SERVICE) as AudioManager).mode != AudioManager.MODE_NORMAL
            if (Info.prefs(c).getBoolean("lock", false) && Settings.canDrawOverlays(c) && !inCall)
                startActivity(Intent(c, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("w", "Widgets", NotificationManager.IMPORTANCE_MIN))
        startForeground(1, Notification.Builder(this, "w").setContentTitle("Widgets active")
            .setSmallIcon(android.R.drawable.ic_menu_today).build())
        registerReceiver(receiver, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_BATTERY_CHANGED) })
    }
    override fun onDestroy() { unregisterReceiver(receiver); super.onDestroy() }
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null
}

class LockActivity : Activity() {
    private var startY = 0f
    private var torchOn = false
    private val torch = object : android.hardware.camera2.CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) { if (id == "0") torchOn = on }
    }
    private fun toggleTorch() {
        try { getSystemService(android.hardware.camera2.CameraManager::class.java).setTorchMode("0", !torchOn) }
        catch (e: Exception) { Toast.makeText(this, "Torch unavailable", Toast.LENGTH_SHORT).show() }
    }
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = finish()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        getSystemService(android.hardware.camera2.CameraManager::class.java).registerTorchCallback(torch, null)
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
    }
    override fun onDestroy() {
        getSystemService(android.hardware.camera2.CameraManager::class.java).unregisterTorchCallback(torch)
        unregisterReceiver(unlocked); super.onDestroy()
    }
    override fun onResume() {
        super.onResume()
        val h = (76 * resources.displayMetrics.density).toInt()
        val gap = h / 10
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(gap, h, gap, gap)
        }
        fun params(width: Int, weight: Float) = LinearLayout.LayoutParams(width, h, weight).apply { setMargins(gap, gap, gap, gap) }
        listOf(R.layout.w_time, R.layout.w_date).forEach {
            root.addView(layoutInflater.inflate(it, root, false), params(-1, 0f))
        }
        fun card(label: String) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 18f
            gravity = android.view.Gravity.CENTER; setBackgroundResource(R.drawable.card)
            setPadding(gap, 0, gap, 0)
        }
        val tools = LinearLayout(this)
        val alarm = getSystemService(AlarmManager::class.java).nextAlarmClock
        val time = if (alarm == null) "Off" else
            android.text.format.DateFormat.format("EEE HH:mm", alarm.triggerTime).toString()
        val power = LinearLayout(this)
        power.addView(layoutInflater.inflate(R.layout.w_battery, power, false), params(0, 1f))
        power.addView(card("⏰ $time"), params(0, 1f))
        root.addView(power)
        tools.addView(layoutInflater.inflate(R.layout.w_weather, tools, false), params(0, 2f))
        tools.addView(card("🔦").apply { setOnClickListener { toggleTorch() } }, params(0, 1f))
        tools.addView(card("📷").apply { setOnClickListener {
            try { startActivity(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)) }
            catch (e: Exception) { Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show() }
        } }, params(0, 1f))
        root.addView(tools)
        root.addView(android.view.View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(android.view.View(this).apply { setBackgroundColor(Color.GRAY) },
            LinearLayout.LayoutParams(h * 3 / 2, gap / 2).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL; bottomMargin = gap * 2 })
        setContentView(root)
        findViewById<TextView>(R.id.battery).text = Info.battery(this)
        findViewById<TextView>(R.id.weather).text = Info.weather(this)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) startY = e.y
        if (e.action == MotionEvent.ACTION_UP && startY - e.y > 150) finish()
        return true
    }
}
