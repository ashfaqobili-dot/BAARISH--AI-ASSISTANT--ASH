package com.baarish.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import org.json.JSONObject

object ContactTools {

    private val mh = Handler(Looper.getMainLooper())

    fun safeStart(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        mh.post {
            val l = BaarishAccessibilityService.instance ?: context
            try { l.startActivity(intent) } catch (_: Exception) { try { context.startActivity(intent) } catch (_: Exception) {} }
        }
    }

    @Suppress("DEPRECATION") private fun setLegacySpeaker(am: AudioManager) { am.isSpeakerphoneOn = true }
    @Suppress("DEPRECATION") private fun getLegacySms(): SmsManager = SmsManager.getDefault()

    private fun enableSpeakerAfterDial(context: Context) {
        Thread {
            try {
                Thread.sleep(1900)
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
                else setLegacySpeaker(am)
            } catch (_: Exception) {}
        }.start()
    }

    fun launchApp(context: Context, query: String): String {
        val cleaned = query.trim().lowercase().removePrefix("my ").removePrefix("the ").removeSuffix(" app").trim()
        val q = when (cleaned) { "yt" -> "youtube"; "wa", "whats app" -> "whatsapp"; "mail", "mails", "email" -> "gmail"; "dialer", "dialing pad", "dialpad" -> "phone"; else -> cleaned }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) } ?: return "App '$query' not found."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "Cannot open ${match.loadLabel(pm)}."
        safeStart(context, launch); try { Thread.sleep(1000) } catch (_: Exception) {}
        return "Opened ${match.loadLabel(pm)}."
    }

    fun contactTool(context: Context, name: String, args: JSONObject): String {
        val rawInput = args.optString("contact_name").trim()
        val rawDigits = rawInput.replace(Regex("[^0-9+*#]"), "")
        if (name == "make_call" && rawDigits.length >= 7 && rawInput.none { it.isLetter() }) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "Call permission not granted."
            val spk = args.optBoolean("speakerphone", false)
            safeStart(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$rawDigits"))); if (spk) enableSpeakerAfterDial(context)
            return "Calling $rawDigits now."
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission not granted."
        val q = rawInput.lowercase()
        val exact = mutableListOf<Pair<String, String>>(); val starts = mutableListOf<Pair<String, String>>(); val contains = mutableListOf<Pair<String, String>>(); val seen = mutableSetOf<String>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME); val numi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val n = c.getString(ni) ?: continue; val num = c.getString(numi) ?: continue; val l = n.lowercase()
                if (seen.add(l)) when { l == q -> exact.add(n to num); l.startsWith(q) -> starts.add(n to num); l.contains(q) -> contains.add(n to num) }
            }
        }
        val matches = when { exact.isNotEmpty() -> exact; starts.isNotEmpty() -> starts; else -> contains }
        if (matches.isEmpty()) return "No contact found matching '$q'."
        if (matches.size > 1) return "Multiple contacts matched: ${matches.take(4).joinToString(", ") { it.first }}. Ask which one."
        val (mName, num) = matches.first(); val msg = args.optString("message").trim()
        return when (name) {
            "make_call" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return "Call permission not granted."
                val spk = args.optBoolean("speakerphone", false)
                safeStart(context, Intent(Intent.ACTION_CALL, Uri.parse("tel:$num"))); if (spk) enableSpeakerAfterDial(context)
                if (spk) "Calling $mName on speakerphone." else "Calling $mName now."
            }
            "send_sms" -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return "SMS permission not granted."
                try {
                    val sm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(SmsManager::class.java) else getLegacySms()
                    if (msg.length > 160) sm.sendMultipartTextMessage(num, null, sm.divideMessage(msg), null, null) else sm.sendTextMessage(num, null, msg, null, null)
                    "SMS sent to $mName."
                } catch (_: Exception) { "Could not send SMS. Enable Allow restricted settings for Baarish." }
            }
            else -> {
                var d = num.replace(Regex("[^0-9+]"), "").removePrefix("+")
                if (d.length == 10) d = "91$d" else if (d.startsWith("0") && d.length == 11) d = "91" + d.substring(1)
                safeStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$d&text=${Uri.encode(msg)}")))
                var out = "Opened WhatsApp for $mName."
                val acc = BaarishAccessibilityService.instance
                if (acc != null && args.optBoolean("auto_send", true)) {
                    try { Thread.sleep(1400) } catch (_: Exception) {}
                    if (acc.tapByText("Send")) out = "WhatsApp message sent to $mName."
                }
                out
            }
        }
    }
}
