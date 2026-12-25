package com.baarish.assistant

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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

    fun safeStart(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { (BaarishAccessibilityService.instance ?: context).startActivity(intent) } catch (_: Exception) { try { context.startActivity(intent) } catch (_: Exception) {} }
    }

    fun normName(s: String): String = s.lowercase().replace(Regex("[^a-z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim()

    fun findMatches(context: Context, query: String): List<Pair<String, String>> {
        val raw = query.trim(); val normQ = normName(raw)
        if (normQ.isEmpty()) return emptyList()
        val exact = mutableListOf<Pair<String, String>>(); val starts = mutableListOf<Pair<String, String>>(); val contains = mutableListOf<Pair<String, String>>()
        val fuzzy = mutableListOf<Pair<String, String>>(); val seen = mutableSetOf<String>()
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val dName = c.getString(0)?.trim() ?: continue
                    val num = c.getString(1)?.replace(Regex("[^0-9+]"), "") ?: continue
                    if (num.length < 3 || !seen.add("$dName|$num")) continue
                    val nName = normName(dName)
                    when {
                        nName == normQ || dName.lowercase().contains(raw.lowercase()) && raw.length >= 3 && nName.split(" ").contains(normQ) -> exact.add(dName to num)
                        nName.startsWith(normQ) || nName.split(" ").any { it.startsWith(normQ) } -> starts.add(dName to num)
                        nName.contains(normQ) || normQ.contains(nName) && nName.length >= 3 -> contains.add(dName to num)
                        normQ.length >= 3 && editDist(normQ, nName.split(" ").firstOrNull() ?: nName) <= 1 -> fuzzy.add(dName to num)
                    }
                }
            }
        } catch (_: Exception) {}
        val picked = when { exact.isNotEmpty() -> exact; starts.isNotEmpty() -> starts; contains.isNotEmpty() -> contains; else -> fuzzy }
        return picked.distinctBy { it.second }.take(5)
    }

    private fun editDist(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 9
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]; dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    fun enableSpeakerAfterDial(context: Context) {
        val h = Handler(Looper.getMainLooper())
        listOf(1800L, 3200L).forEach { delay ->
            h.postDelayed({
                try {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    am.mode = AudioManager.MODE_IN_CALL
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        am.availableCommunicationDevices.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
                    } else setLegacySpeaker(am)
                } catch (_: Exception) {}
                BaarishAccessibilityService.instance?.tapByText("Speaker")
            }, delay)
        }
    }

    @Suppress("DEPRECATION") private fun setLegacySpeaker(am: AudioManager) { am.isSpeakerphoneOn = true }
    @Suppress("DEPRECATION") private fun getLegacySms(): SmsManager = SmsManager.getDefault()

    fun launchApp(context: Context, appQuery: String): String {
        val raw = appQuery.trim().lowercase().replace(Regex("[^a-z0-9\\s]"), "").trim()
        if (raw.isEmpty()) return "Tell me which app to open."
        val pkgAliases = mapOf(
            "whatsapp" to "com.whatsapp", "wa" to "com.whatsapp", "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube", "instagram" to "com.instagram.android", "insta" to "com.instagram.android",
            "chrome" to "com.android.chrome", "camera" to "com.android.camera", "maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm", "spotify" to "com.spotify.music", "telegram" to "org.telegram.messenger",
            "settings" to "com.android.settings", "play store" to "com.android.vending", "phone" to "com.google.android.dialer"
        )
        pkgAliases[raw]?.let { p -> context.packageManager.getLaunchIntentForPackage(p)?.let { safeStart(context, it); return "Opening $appQuery." } }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == raw }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().startsWith(raw) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(raw) }
            ?: return "I couldn't find '$appQuery' installed."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "Cannot launch '$appQuery'."
        safeStart(context, launch); return "Opening ${match.loadLabel(pm)}."
    }

    fun saveContact(context: Context, name: String, number: String): String {
        val cleanName = name.trim(); val cleanNum = number.replace(Regex("[^0-9+*#]"), "")
        if (cleanName.isEmpty() || cleanNum.isEmpty()) return "Provide both a name and phone number."
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            safeStart(context, Intent(Intent.ACTION_INSERT).apply { type = ContactsContract.Contacts.CONTENT_TYPE; putExtra(ContactsContract.Intents.Insert.NAME, cleanName); putExtra(ContactsContract.Intents.Insert.PHONE, cleanNum) })
            return "Opened Contacts to save $cleanName. Grant Save Contacts permission in Settings for silent saving."
        }
        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI).withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0).withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE).withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName).build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0).withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE).withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNum).withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build())
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            "Saved $cleanName ($cleanNum) to your contacts."
        } catch (e: Exception) { "Could not save contact: ${e.message}" }
    }

    fun searchContactsText(context: Context, query: String): String {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission is not granted."
        val matches = findMatches(context, query)
        if (matches.isEmpty()) return "No contacts found matching '$query'."
        return matches.take(5).joinToString(", ") { "${it.first} (${it.second})" }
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
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "Contacts permission not granted. Open Settings -> Lock-Screen, Battery & SMS."
        val matches = findMatches(context, rawInput)
        if (matches.isEmpty()) return "No contact found matching '$rawInput'."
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
                } catch (_: Exception) { "Could not send SMS. Enable Allow restricted settings in App Info." }
            }
            else -> WhatsAppTools.sendMessage(context, rawInput, msg)
        }
    }
}

