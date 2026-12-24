package com.manish.launcher

import android.appwidget.*
import android.content.*
import android.os.BatteryManager
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object Info {
    fun prefs(c: Context) = c.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun battery(c: Context): String {
        val i = c.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return "Battery ?"
        val pct = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        return (if (plugged) "⚡ " else "🔋 ") + "$pct%"
    }

    fun weather(c: Context) = prefs(c).getString("weather", "Set city in ⚙")!!

    fun update(c: Context) {
        put(c, TimeWidget::class.java, R.layout.w_time, 0, "")
        put(c, DateWidget::class.java, R.layout.w_date, 0, "")
        put(c, BatteryWidget::class.java, R.layout.w_battery, R.id.battery, battery(c))
        put(c, WeatherWidget::class.java, R.layout.w_weather, R.id.weather, weather(c))
    }

    private fun put(c: Context, cls: Class<*>, layout: Int, id: Int, text: String) {
        val views = RemoteViews(c.packageName, layout)
        if (id != 0) views.setTextViewText(id, text)
        AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c, cls), views)
    }

    fun fetch(c: Context, force: Boolean = false, done: () -> Unit = {}) {
        val p = prefs(c)
        val city = p.getString("city", "")!!
        if (city.isEmpty() || (!force && System.currentTimeMillis() - p.getLong("fetched", 0) < 1_800_000)) return done()
        thread {
            try {
                val g = JSONObject(URL("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" +
                    URLEncoder.encode(city, "UTF-8")).readText()).getJSONArray("results").getJSONObject(0)
                val now = JSONObject(URL("https://api.open-meteo.com/v1/forecast?latitude=${g.getDouble("latitude")}" +
                    "&longitude=${g.getDouble("longitude")}&current=temperature_2m,weather_code").readText())
                    .getJSONObject("current")
                val icon = when (now.getInt("weather_code")) {
                    0 -> "☀️"; 1, 2, 3 -> "⛅"; 45, 48 -> "🌫️"; in 71..77, 85, 86 -> "❄️"; in 95..99 -> "⛈️"; else -> "🌧️"
                }
                p.edit().putString("weather", "$icon ${Math.round(now.getDouble("temperature_2m"))}°C")
                    .putLong("fetched", System.currentTimeMillis()).apply()
                update(c)
            } catch (e: Exception) { }
            done()
        }
    }
}

open class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        Info.update(c)
        val pending = goAsync()
        Info.fetch(c.applicationContext) { pending.finish() }
    }
}
class TimeWidget : BaseWidget()
class DateWidget : BaseWidget()
class BatteryWidget : BaseWidget()
class WeatherWidget : BaseWidget()
