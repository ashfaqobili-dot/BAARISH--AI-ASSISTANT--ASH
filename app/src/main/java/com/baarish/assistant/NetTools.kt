package com.baarish.assistant

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object NetTools {

    fun webSearch(query: String, provider: String, apiKey: String): String {
        if (provider == "gemini" && apiKey.isNotEmpty()) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", "Search and summarize concisely: $query")))))
                    .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                val c = (url.openConnection() as HttpURLConnection).apply { requestMethod = "POST"; setRequestProperty("Content-Type", "application/json"); connectTimeout = 8000; readTimeout = 15000; doOutput = true }
                OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                if (c.responseCode in 200..299) {
                    val txt = BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }; c.disconnect()
                    val ans = JSONObject(txt).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text", "") ?: ""
                    if (ans.isNotEmpty()) return ans
                } else c.disconnect()
            } catch (_: Exception) {}
        }
        return quickLookup(query) ?: "No instant web result found for '$query'."
    }

    fun quickLookup(query: String): String? {
        try {
            val abs = JSONObject(httpGet("https://api.duckduckgo.com/?q=${Uri.encode(query)}&format=json&no_html=1&skip_disambig=1")).optString("AbstractText", "")
            if (abs.isNotEmpty()) return abs
            val ext = JSONObject(httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/${Uri.encode(query.trim().replace(" ", "_"))}")).optString("extract", "")
            if (ext.isNotEmpty()) return ext
        } catch (_: Exception) {}
        return null
    }

    fun fetchWeather(city: String): String {
        return try {
            val geo = JSONObject(httpGet("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1"))
            val loc = geo.optJSONArray("results")?.optJSONObject(0) ?: return "City '$city' not found."
            val cur = JSONObject(httpGet("https://api.open-meteo.com/v1/forecast?latitude=${loc.getDouble("latitude")}&longitude=${loc.getDouble("longitude")}&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m")).getJSONObject("current")
            val desc = when (cur.optInt("weather_code", 0)) { 0 -> "Clear sky"; in 1..3 -> "Partly cloudy"; 45, 48 -> "Foggy"; in 51..67 -> "Rain"; in 71..77 -> "Snow"; in 80..82 -> "Showers"; in 95..99 -> "Storm"; else -> "Cloudy" }
            "Weather in ${loc.optString("name", city)}: ${cur.optDouble("temperature_2m")}°C, $desc, humidity ${cur.optInt("relative_humidity_2m")}%, wind ${cur.optDouble("wind_speed_10m")} km/h."
        } catch (_: Exception) { "Could not fetch weather right now." }
    }

    private fun httpGet(urlStr: String): String {
        val c = (URL(urlStr).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", "BaarishAI/1.0") }
        return BufferedReader(InputStreamReader(c.inputStream)).use { it.readText() }.also { c.disconnect() }
    }
}
