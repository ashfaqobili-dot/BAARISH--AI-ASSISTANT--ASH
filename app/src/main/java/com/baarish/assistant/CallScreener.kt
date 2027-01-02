package com.baarish.assistant

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import org.json.JSONObject

object CallScreener {

  fun resolveCallerName(context: Context, rawNumber: String?): String {
    val num = rawNumber?.trim().orEmpty()
    if (num.isNotEmpty() && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
      try {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num))
        context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
          if (c.moveToFirst()) return c.getString(0) ?: num
        }
      } catch (_: Exception) {}
    }
    if (num.isNotEmpty()) return num
    val acc = BaarishAccessibilityService.instance
    if (acc != null) {
      val line = acc.readScreenSummary().lines().firstOrNull { !it.startsWith("APP:") && !it.startsWith("[") && it.length in 2..35 }
      if (!line.isNullOrBlank()) return line
    }
    return "Unknown caller"
  }

  fun answerCall(context: Context): Boolean {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return false
    return try {
      val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
      @Suppress("DEPRECATION") tm.acceptRingingCall(); true
    } catch (_: Exception) { false }
  }

  fun rejectCall(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return false
    return try {
      val tm = context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
      @Suppress("DEPRECATION") tm.endCall()
    } catch (_: Exception) { false }
  }

  fun sendCallReply(context: Context, caller: String, message: String): String {
    val msg = message.trim()
    if (msg.isEmpty() || caller == "Unknown caller") return "Call rejected."
    if (BaarishAccessibilityService.instance != null) {
      val waRes = WhatsAppTools.sendMessage(context, caller, msg)
      if (waRes.startsWith("Sent ")) return "Rejected call and sent WhatsApp to $caller: $msg"
    }
    return ContactTools.contactTool(context, "send_sms", JSONObject().put("contact_name", caller).put("message", msg))
  }
}

class CallReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
    val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
    if (!BaarishService.isRunning && !prefs.getBoolean("service_enabled", false)) return
    if (state == TelephonyManager.EXTRA_STATE_RINGING) {
      @Suppress("DEPRECATION") val incoming = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER) ?: ""
      val svc = Intent(context, BaarishService::class.java).apply { action = BaarishService.ACTION_INCOMING_CALL; putExtra("caller_number", incoming) }
      try { ContextCompat.startForegroundService(context, svc) } catch (_: Exception) {}
    } else if (state == TelephonyManager.EXTRA_STATE_IDLE) {
      try { context.startService(Intent(context, BaarishService::class.java).apply { action = BaarishService.ACTION_CALL_ENDED }) } catch (_: Exception) {}
    }
  }
}
