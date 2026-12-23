package com.srizwan.widget

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

enum class Sky(val label: String) { SUN("রোদ"), CLOUD("মেঘ"), RAIN("বৃষ্টি"), MONSOON("বর্ষা"), STORM("ঝড়"), FOG("কুয়াশা"), SNOW("তুষার") }

/** Current weather of the chosen city from open-meteo.com (no key). Cached for 30 minutes; offline keeps the last value for 3 hours. */
object Weather {
    @Volatile private var busy = false
    @Volatile private var tried = 0L

    fun kind(code: Int) = when (code) {
        3 -> Sky.CLOUD
        45, 48 -> Sky.FOG
        65, 67, 82 -> Sky.MONSOON
        in 51..63, 66, 80, 81 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.SUN
    }

    fun refresh(store: WidgetStore) {
        val now = System.currentTimeMillis()
        val city = store.city.coerceIn(CITIES.indices)
        if (busy || now - tried < 60_000 || (store.wxCity == city && now - store.wxTime < 1_800_000)) return
        busy = true
        tried = now
        thread {
            try {
                val c = CITIES[city]
                val con = URL("https://api.open-meteo.com/v1/forecast?latitude=${c.second}&longitude=${c.third}&current=temperature_2m,weather_code")
                    .openConnection() as HttpURLConnection
                con.connectTimeout = 8000
                con.readTimeout = 8000
                val j = JSONObject(con.inputStream.bufferedReader().use { it.readText() }).getJSONObject("current")
                store.saveWeather(j.getInt("weather_code"), j.getDouble("temperature_2m").toFloat(), city)
            } catch (_: Exception) {
            } finally {
                busy = false
            }
        }
    }
}
