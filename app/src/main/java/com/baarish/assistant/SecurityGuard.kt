package com.baarish.assistant

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import java.net.URI

object SecurityGuard {

  private val officialDomains = mapOf(
    "sbi" to listOf("sbi.co.in", "onlinesbi.sbi", "yonosbi.com"),
    "hdfc" to listOf("hdfcbank.com", "hdfcbank.net.in"),
    "icici" to listOf("icicibank.com"),
    "axis" to listOf("axisbank.com"),
    "paytm" to listOf("paytm.com", "paytmbank.com"),
    "phonepe" to listOf("phonepe.com"),
    "gpay" to listOf("pay.google.com", "google.com"),
    "amazon" to listOf("amazon.in", "amazon.com"),
    "flipkart" to listOf("flipkart.com"),
    "aadhaar" to listOf("uidai.gov.in"),
    "uidai" to listOf("uidai.gov.in"),
    "irctc" to listOf("irctc.co.in")
  )

  fun checkLinkSafety(context: Context, rawInput: String = ""): String {
    var raw = rawInput.trim()
    if (raw.isEmpty()) {
      try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        raw = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
      } catch (_: Exception) {}
    }
    val urlMatch = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE).find(raw)?.value
      ?: if (raw.contains(".") && !raw.contains(" ")) "http://$raw" else ""
    if (urlMatch.isEmpty()) return "Paste or copy a link first, then ask 'Is this link safe?'."

    val host = try { URI(urlMatch).host?.lowercase().orEmpty() } catch (_: Exception) { "" }
    if (host.isEmpty()) return "⚠️ Could not parse domain from '$urlMatch'. Be cautious before opening."

    val risks = mutableListOf<String>()
    if (urlMatch.startsWith("http://", true)) risks.add("Unencrypted HTTP (not HTTPS)")
    if (urlMatch.contains("@")) risks.add("Contains '@' redirect trick")
    if (host.matches(Regex("\\d+\\.\\d+\\.\\d+\\.\\d+"))) risks.add("Uses raw IP address instead of a real domain")
    if (host.contains("xn--")) risks.add("Punycode lookalike characters detected")
    if (host.count { it == '.' } >= 4) risks.add("Excessive subdomains (common in phishing)")

    val shadyTlds = listOf(".xyz", ".top", ".tk", ".ml", ".ga", ".cf", ".click", ".zip", ".loan", ".work", ".ru")
    if (shadyTlds.any { host.endsWith(it) }) risks.add("High-risk domain extension (${host.substringAfterLast('.')})")

    val shorteners = listOf("bit.ly", "tinyurl.com", "cutt.ly", "t.co", "rb.gy", "is.gd")
    if (host in shorteners) risks.add("Shortened URL hides final destination")

    val fullLow = urlMatch.lowercase()
    for ((brand, allowed) in officialDomains) {
      if (fullLow.contains(brand) && allowed.none { host == it || host.endsWith(".$it") }) {
        risks.add("Mentions '$brand' but domain '$host' is NOT official (${allowed.first()})")
      }
    }

    return if (risks.isEmpty()) {
      "✅ Looks reasonably safe ($host). Still double-check before entering passwords or UPI PIN."
    } else if (risks.size >= 2 || risks.any { it.contains("NOT official") || it.contains("raw IP") || it.contains("redirect") }) {
      "🚨 HIGH PHISHING RISK ($host): ${risks.joinToString("; ")}. Do NOT open or enter OTP/UPI!"
    } else {
      "⚠️ CAUTION ($host): ${risks.joinToString("; ")}. Verify sender before tapping."
    }
  }
  fun auditPhoneSecurity(context: Context): String {
    var score = 100
    val issues = mutableListOf<String>()

    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    if (!km.isDeviceSecure) {
      score -= 35; issues.add("Screen lock PIN/pattern is OFF")
    }

    val adbOn = try { Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) != 0 } catch (_: Exception) { false }
    if (adbOn) {
      score -= 20; issues.add("USB Debugging (ADB) is ON — turn off unless developing")
    }

    val devOn = try { Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0 } catch (_: Exception) { false }
    if (devOn && !adbOn) {
      score -= 5; issues.add("Developer Options is ON")
    }

    val vpnOn = try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
      val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
      caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    } catch (_: Exception) { false }

    val tips = if (issues.isEmpty()) "All core phone checks look clean!" else "Fix: ${issues.joinToString("; ")}."
    val vpnTxt = if (vpnOn) "VPN: Active" else "VPN: Off (optional on public Wi-Fi)"
    return "🛡️ Phone Security Score: ${score.coerceAtLeast(0)}/100. $vpnTxt. $tips"
  }
}
  
