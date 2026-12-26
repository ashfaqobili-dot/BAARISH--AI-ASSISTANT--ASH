package com.baarish.assistant

import android.Manifest
import android.content.ContentProviderOperation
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
import kotlin.math.min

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

    fun enableSpeakerAfterDial(context: Context) {
        Thread {
            try {
                Thread.sleep(2000)
                val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { am.setCommunicationDevice(it) }
                else setLegacySpeaker(am)
            } catch (_: Exception) {}
        }.start()
    }

    fun launchApp(context: Context, query: String): String {
        val cleaned = query.trim().lowercase().removePrefix("my ").removePrefix("the ").removeSuffix(" app").trim()
        val q = when (cleaned) { "yt" -> "youtube"; "wa", "whats app" -> "whatsapp"; "mail", "mails", "email" -> "gmail"; "dialer", "dialing pad", "dialpad" -> "phone"; "linkdin" -> "linkedin"; else -> cleaned }
        val pm = context.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == q } ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(q) } ?: return "App '$query' not found."
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return "Cannot open ${match.loadLabel(pm)}."
        safeStart(context, launch); try { Thread.sleep(1000) } catch (_: Exception) {}
        return "Opened ${match.loadLabel(pm)}."
    }

    fun findMatches(context: Context, rawQuery: String): List<Pair<String, String>> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val q = rawQuery.replace(Regex("[^a-zA-Z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val qWords = q.split(" ").filter { it.isNotEmpty() }

        val scored = mutableListOf<Triple<Int, String, String>>()
        val seenNums = HashSet<String>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val n = c.getString(ni) ?: continue
                val num = c.getString(numi) ?: continue
                val tail = num.replace(Regex("[^0-9]"), "").takeLast(10)
                if (tail.isEmpty() || !seenNums.add(tail)) continue

                val clean = n.replace(Regex("[^a-zA-Z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim().lowercase()
                val words = clean.split(" ").filter { it.isNotEmpty() }
                val score = when {
                    clean == q -> 100
                    clean.startsWith(q) -> 90
                    words.any { it == q } -> 85
                    qWords.all { qw -> words.any { it == qw || it.startsWith(qw) } } -> 80
                    clean.contains(q) -> 70
                    q.length >= 4 && words.any { w -> w.length >= 3 && editDist(w, q) <= 2 } -> 55
                    else -> 0
                }
                if (score > 0) scored.add(Triple(score, n, num))
            }
        }
        if (scored.isEmpty()) return emptyList()
        scored.sortByDescending { it.first }
        val topScore = scored.first().first
        return scored.filter { it.first >= topScore - 5 }.map { it.second to it.third }
    }

    private fun editDist(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
        }
        return dp[a.length][b.length]
    }

    fun saveContact(context: Context, name: String, phone: String): String {
        val n = name.trim(); val p = phone.replace(Regex("[^0-9+*#]"), "")
        if (n.isEmpty() || p.length < 3) return "Need both a contact name and valid phone number."
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            safeStart(context, Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.NAME, n)
                putExtra(ContactsContract.Intents.Insert.PHONE, p)
            })
            return "Opened save contact screen for $n ($p)."
        }
        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI).withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null).withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0).withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE).withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, n).build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI).withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0).withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE).withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, p).withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build())
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            "Saved $n ($p) to your contacts."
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
        if (name == "make_call" && rawDigits.length >= 3 && rawInput.none { it.isLetter() }) {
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
