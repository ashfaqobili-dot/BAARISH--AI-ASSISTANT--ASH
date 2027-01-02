package com.baarish.assistant

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object LaptopBridge {

  fun configure(context: Context, ip: String, pin: String, port: Int = 8765): String {
    val cleanIp = ip.trim().replace(Regex("[^0-9.]"), "")
    val cleanPin = pin.trim()
    if (cleanIp.isEmpty() || cleanPin.isEmpty()) return "Need both laptop IP (e.g. 192.168.1.12) and PIN."
    context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit()
      .putString("laptop_ip", cleanIp)
      .putInt("laptop_port", port.coerceIn(1024, 65535))
      .putString("laptop_pin", cleanPin)
      .apply()
    return "Saved Laptop Bridge ($cleanIp:$port). Make sure BaarishDesktop is open on the same Wi-Fi!"
  }

  fun sendCommand(context: Context, command: String): String {
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    val ip = prefs.getString("laptop_ip", "")?.trim().orEmpty()
    val port = prefs.getInt("laptop_port", 8765)
    val pin = prefs.getString("laptop_pin", "")?.trim().orEmpty()
    if (ip.isEmpty() || pin.isEmpty()) {
      return "Laptop is not paired yet. Say 'Connect laptop 192.168.x.x pin 1234' using the IP & PIN shown on BaarishDesktop."
    }
    return try {
      val url = URL("http://$ip:$port/cmd")
      val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("X-Baarish-Pin", pin)
        connectTimeout = 4500
        readTimeout = 25000
        doOutput = true
      }
      OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
        it.write(JSONObject().put("command", command).toString())
      }
      val code = conn.responseCode
      val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
      val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
      conn.disconnect()
      val obj = JSONObject(text)
      if (code in 200..299) obj.optString("reply", "Done on laptop.")
      else "Laptop error: ${obj.optString("error", "HTTP $code")}"
    } catch (_: Exception) {
      "Could not reach your laptop at $ip:$port. Check that BaarishDesktop is running on the same Wi-Fi."
    }
  }
}
