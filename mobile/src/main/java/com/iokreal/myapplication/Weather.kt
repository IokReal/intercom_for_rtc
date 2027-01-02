package com.iokreal.myapplication

import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

data class WeatherLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

data class WeatherInfo(
    val temperatureC: Double,
    val weatherCode: Int
) {
    val description: String
        get() = WeatherRepository.describe(weatherCode).first

    val icon: String
        get() = WeatherRepository.describe(weatherCode).second

    fun temperatureText(): String {
        val rounded = temperatureC.roundToInt()
        return String.format(Locale.US, "%d°C", rounded)
    }
}

object WeatherRepository {
    private const val TAG = "WeatherRepository"

    fun geocode(city: String): WeatherLocation? {
        val query = URLEncoder.encode(city.trim(), "UTF-8")
        val url = URL("https://geocoding-api.open-meteo.com/v1/search?name=$query&count=5&language=ru&format=json")
        val body = httpGet(url) ?: return null
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        var chosen: JSONObject? = null
        for (i in 0 until results.length()) {
            val item = results.getJSONObject(i)
            if (chosen == null) chosen = item
            if (item.optString("country_code").equals("RU", ignoreCase = true)) {
                chosen = item
                break
            }
        }
        val item = chosen ?: return null
        val name = item.optString("name").ifBlank { city.trim() }
        return WeatherLocation(
            name = name,
            latitude = item.getDouble("latitude"),
            longitude = item.getDouble("longitude")
        )
    }

    fun fetch(latitude: Double, longitude: Double): WeatherInfo? {
        val url = URL(
            String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true&timezone=auto",
                latitude,
                longitude
            )
        )
        val body = httpGet(url) ?: return null
        val current = JSONObject(body).optJSONObject("current_weather") ?: return null
        return WeatherInfo(
            temperatureC = current.getDouble("temperature"),
            weatherCode = current.optInt("weathercode", 0)
        )
    }

    private fun httpGet(url: URL): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "intercom_for_rtc")
            }
            val code = connection.responseCode
            if (code != 200) {
                Log.e(TAG, "HTTP $code for $url")
                return null
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            Log.e(TAG, "Weather request failed: ${e.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun describe(code: Int): Pair<String, String> = when (code) {
        0 -> "Ясно" to "☀️"
        1 -> "Преимущественно ясно" to "🌤️"
        2 -> "Переменная облачность" to "⛅"
        3 -> "Пасмурно" to "☁️"
        45, 48 -> "Туман" to "🌫️"
        51, 53, 55, 56, 57 -> "Морось" to "🌦️"
        61, 63, 65, 66, 67 -> "Дождь" to "🌧️"
        71, 73, 75, 77 -> "Снег" to "🌨️"
        80, 81, 82 -> "Ливень" to "🌦️"
        85, 86 -> "Снегопад" to "🌨️"
        95, 96, 99 -> "Гроза" to "⛈️"
        else -> "Погода" to "🌡️"
    }
}
