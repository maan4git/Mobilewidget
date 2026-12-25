package com.manish.launcher

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.*
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

class App(val name: String, val component: ComponentName, val icon: Drawable)

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("launcher", MODE_PRIVATE) }
    private val usage by lazy { getSharedPreferences("usage", MODE_PRIVATE) }
    private val host by lazy { AppWidgetHost(this, 1) }
    private val manager by lazy { AppWidgetManager.getInstance(this) }
    private lateinit var widgetBox: LinearLayout
    private lateinit var grid: LinearLayout
    private lateinit var search: EditText
    private var apps = listOf<App>()
    private var pending = -1
    private lateinit var header: LinearLayout

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun ids() = prefs.getString("widgets", "")!!.split(",").mapNotNull { it.toIntOrNull() }
    private fun saveIds(l: List<Int>) = prefs.edit().putString("widgets", l.joinToString(",")).apply()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pending = state?.getInt("pending", -1) ?: -1
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(8), dp(12), dp(8), 0)
        }
        val bar = LinearLayout(this)
        search = EditText(this).apply {
            hint = "Search apps"; setSingleLine()
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = draw()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        bar.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(Button(this).apply { text = "⚙ Settings"; setOnClickListener { menu() } }, -2, -2)
        root.addView(bar)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        widgetBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(header); body.addView(widgetBox); body.addView(grid)
        root.addView(ScrollView(this).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 9)
        showWidgets()
    }

    override fun onStart() { super.onStart(); host.startListening() }
    override fun onStop() { super.onStop(); host.stopListening() }
    override fun onResume() {
        super.onResume()
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (prefs.getString("day", "") != today) {
            usage.edit().clear().apply()
            prefs.edit().putString("day", today).apply()
        }
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(main, 0)
            .map { App(it.loadLabel(packageManager).toString(),
                ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                it.loadIcon(packageManager)) }
            .sortedBy { it.name.lowercase() }
        draw()
        startForegroundService(Intent(this, LockService::class.java))
        Info.update(this)
        fillHeader()
        Info.fetch(applicationContext) { runOnUiThread { fillHeader() } }
    }
    private fun fillHeader() {
        header.removeAllViews()
        fun params(width: Int, weight: Float) =
            LinearLayout.LayoutParams(width, dp(64), weight).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        listOf(R.layout.w_time, R.layout.w_date).forEach {
            header.addView(layoutInflater.inflate(it, header, false), params(-1, 0f))
        }
        val row = LinearLayout(this)
        listOf(R.layout.w_battery, R.layout.w_weather).forEach {
            row.addView(layoutInflater.inflate(it, row, false), params(0, 1f))
        }
        header.addView(row)
        header.findViewById<TextView>(R.id.battery).text = Info.battery(this)
        header.findViewById<TextView>(R.id.weather).text = Info.weather(this)
    }
    override fun onNewIntent(intent: Intent?) { super.onNewIntent(intent); search.setText("") }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { search.setText("") }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("pending", pending) }

    private fun count(a: App) = usage.getInt(a.component.flattenToString(), 0)

    private fun draw() {
        grid.removeAllViews()
        val q = search.text.toString().trim()
        val top = apps.filter { count(it) > 0 }.sortedByDescending { count(it) }.take(4).toSet()
        var list = apps.filter { it.name.contains(q, ignoreCase = true) }
        if (prefs.getBoolean("mostUsedFirst", false)) list = list.sortedByDescending { count(it) }
        list.chunked(4).forEach { chunk ->
            val row = LinearLayout(this)
            chunk.forEach { app ->
                val size = if (app in top) 76 else if (count(app) > 0) 64 else 52
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    setOnClickListener { open(app) }
                    setOnLongClickListener {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + app.component.packageName))); true
                    }
                }
                cell.addView(ImageView(this).apply { setImageDrawable(app.icon) }, dp(size), dp(size))
                cell.addView(TextView(this).apply {
                    text = app.name; textSize = 14f; setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    setSingleLine(); ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(cell, LinearLayout.LayoutParams(0, dp(112), 1f))
            }
            repeat(4 - chunk.size) { row.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f)) }
            grid.addView(row)
        }
    }

    private fun open(app: App) {
        if (app.component.packageName == packageName) return menu()
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            usage.edit().putInt(app.component.flattenToString(), count(app) + 1).apply()
            search.setText("")
        } catch (e: Exception) { toast("Can't open ${app.name}") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun choose(title: String, items: List<String>, pick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setItems(items.toTypedArray()) { _, i -> pick(i) }.show()
    }

    private fun widgetName(id: Int) = manager.getAppWidgetInfo(id)?.loadLabel(packageManager) ?: "Widget"

    private fun menu() {
        val top = prefs.getBoolean("mostUsedFirst", false)
        choose("Settings", listOf(
            if (top) "Use fixed positions" else "Move most used to top",
            "Add widget", "Change widget height", "Remove widget",
            "Set weather city", if (prefs.getBoolean("lock", false)) "Turn lock screen off" else "Turn lock screen on")) { i ->
            when (i) {
                0 -> { prefs.edit().putBoolean("mostUsedFirst", !top).apply(); draw() }
                1 -> addWidget()
                4 -> askCity()
                5 -> toggleLock()
                else -> {
                    val l = ids()
                    if (l.isEmpty()) toast("No widgets yet")
                    else choose("Which widget?", l.map { widgetName(it) }) { n ->
                        if (i == 3) { host.deleteAppWidgetId(l[n]); saveIds(l - l[n]); showWidgets() }
                        else {
                            val heights = listOf(80, 140, 220, 320)
                            choose("Height", listOf("Small", "Medium", "Large", "Extra large")) { h ->
                                prefs.edit().putInt("h${l[n]}", heights[h]).apply(); showWidgets()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun askCity() {
        val input = EditText(this).apply { setText(prefs.getString("city", "")); setSingleLine() }
        AlertDialog.Builder(this).setTitle("Weather city").setView(input)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("city", input.text.toString().trim()).apply()
                Info.fetch(applicationContext, true) { runOnUiThread { fillHeader() } }
            }.show()
    }

    private fun toggleLock() {
        val on = !prefs.getBoolean("lock", false)
        prefs.edit().putBoolean("lock", on).apply()
        if (on && !android.provider.Settings.canDrawOverlays(this))
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")))
    }

    private fun addWidget() {
        val all = manager.installedProviders
        choose("Add widget", all.map {
            val owner = packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(it.provider.packageName, 0))
            "$owner: ${it.loadLabel(packageManager)}"
        }) { i ->
            pending = host.allocateAppWidgetId()
            if (manager.bindAppWidgetIdIfAllowed(pending, all[i].provider)) configure()
            else startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pending)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, all[i].provider), 1)
        }
    }

    private fun configure() {
        if (manager.getAppWidgetInfo(pending)?.configure == null) return keep()
        try { host.startAppWidgetConfigureActivityForResult(this, pending, 0, 2, null) }
        catch (e: Exception) { keep() }
    }

    private fun keep() { saveIds(ids() + pending); showWidgets() }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (result != RESULT_OK) host.deleteAppWidgetId(pending)
        else if (request == 1) configure() else keep()
    }

    private fun showWidgets() {
        widgetBox.removeAllViews()
        var half: LinearLayout? = null
        ids().forEach { id ->
            val info = manager.getAppWidgetInfo(id) ?: return@forEach
            val own = info.provider.packageName == packageName
            val small = own && (info.provider.className.endsWith("BatteryWidget") || info.provider.className.endsWith("WeatherWidget"))
            val height = prefs.getInt("h$id", if (own) 80 else 140)
            val view = host.createView(applicationContext, id, info)
            val width = ((resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt() - 16) / (if (small) 2 else 1)
            view.updateAppWidgetSize(null, width, height, width, height)
            if (small) {
                val row = half ?: LinearLayout(this).also { widgetBox.addView(it) }
                row.addView(view, LinearLayout.LayoutParams(width.let { dp(it) }, dp(height)))
                half = if (half == null) row else null
            } else { half = null; widgetBox.addView(view, LinearLayout.LayoutParams(-1, dp(height))) }
        }
    }
}
