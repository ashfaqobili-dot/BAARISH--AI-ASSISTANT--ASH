package com.baarish.assistant

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

object SetupGuide {

  private data class Step(
    val key: String,
    val badge: String,
    val title: String,
    val why: String,
    val howTo: String,
    val btnText: String,
    val isDone: (Activity) -> Boolean,
    val action: (Activity) -> Unit
  )

  private var dialog: Dialog? = null
  private var currentIdx = 0
  private var awaitingReturn = false
  private var sawAppInfo = false
  private var sawWakeStep = false

  fun isCompleted(context: Context): Boolean =
    context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).getBoolean("setup_guide_done", false)

  fun startIfNeeded(activity: Activity): Boolean {
    if (isCompleted(activity)) return false
    val steps = buildSteps()
    val firstUndone = steps.indexOfFirst { !it.isDone(activity) }
    if (firstUndone == -1) {
      activity.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("setup_guide_done", true).apply()
      return false
    }
    currentIdx = firstUndone
    showStepDialog(activity, steps)
    return true
  }

  fun resetAndLaunch(activity: Activity) {
    sawAppInfo = false; sawWakeStep = false; currentIdx = 0
    activity.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("setup_guide_done", false).apply()
    showStepDialog(activity, buildSteps())
  }

  fun onResumeRefresh(activity: Activity) {
    val d = dialog ?: return
    if (!d.isShowing) return
    val steps = buildSteps()
    if (awaitingReturn) {
      awaitingReturn = false
      if (currentIdx in steps.indices && steps[currentIdx].isDone(activity)) {
        val next = (currentIdx + 1 until steps.size).firstOrNull { !steps[it].isDone(activity) }
        currentIdx = next ?: (steps.size - 1)
      }
    }
    renderStep(activity, steps)
  }

  fun dismiss() {
    try { dialog?.dismiss() } catch (_: Exception) {}
    dialog = null
  }
  private fun buildSteps(): List<Step> = listOf(
    Step(
      key = "basic",
      badge = "STEP 1 • CORE ACCESS",
      title = "Allow Mic, Phone, Call Screen, Contacts & SMS",
      why = "So Baarish can hear your voice, answer/screen incoming calls, call contacts, send SMS, and manage calendar.",
      howTo = "Tap 'Grant Permissions' below and press 'Allow' or 'While using the app' on every popup.",
      btnText = "Grant Permissions →",
      isDone = { a -> missingBasicPerms(a).isEmpty() },
      action = { a ->
        val m = missingBasicPerms(a)
        if (m.isNotEmpty()) ActivityCompat.requestPermissions(a, m.toTypedArray(), 100)
        else openAppInfo(a)
      }
    ),
    Step(
      key = "battery",
      badge = "STEP 2 • ALWAYS READY",
      title = "Turn Off Battery Restriction",
      why = "Android kills background assistants when battery saver runs. Unrestricted keeps wake word active.",
      howTo = "Tap below and choose 'Allow' or select 'Unrestricted' / 'No restrictions'.",
      btnText = "Allow Unrestricted Battery →",
      isDone = { a -> (a.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(a.packageName) },
      action = { a -> safeSettings(a, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}")), Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }
    ),
    Step(
      key = "overlay",
      badge = "STEP 3 • FLOATING HUD",
      title = "Display Over Other Apps",
      why = "Lets the floating Baarish anime overlay pop up smoothly over any app when you call her name.",
      howTo = "Find 'Baarish' in the list and turn the switch ON, then press Back.",
      btnText = "Enable Floating Overlay →",
      isDone = { a -> Settings.canDrawOverlays(a) },
      action = { a -> safeSettings(a, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${a.packageName}")), Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }
    ),
    Step(
      key = "write",
      badge = "STEP 4 • HARDWARE",
      title = "Modify System Settings",
      why = "Lets Baarish adjust screen brightness and display sleep timeout using voice commands.",
      howTo = "Turn ON 'Allow modifying system settings', then press Back.",
      btnText = "Allow System Settings →",
      isDone = { a -> Settings.System.canWrite(a) },
      action = { a -> safeSettings(a, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")), Settings.ACTION_MANAGE_WRITE_SETTINGS) }
    ),
    Step(
      key = "dnd",
      badge = "STEP 5 • SOUND MODES",
      title = "Do Not Disturb Access",
      why = "Required by Android so Baarish can switch your phone to Silent, Vibrate, or DND mode.",
      howTo = "Tap 'Baarish', turn ON Do Not Disturb access, tap Allow, then press Back.",
      btnText = "Allow DND Access →",
      isDone = { a -> a.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted },
      action = { a -> safeSettings(a, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
    ),
    Step(
      key = "fullscreen",
      badge = "STEP 6 • LOCK SCREEN",
      title = "Lock-Screen Wake Permission",
      why = "Allows Baarish to wake up and listen even when your phone screen is locked.",
      howTo = "Turn ON 'Allow full screen notifications' (if shown), then press Back.",
      btnText = "Enable Lock-Screen Wake →",
      isDone = { a -> Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || a.getSystemService(NotificationManager::class.java).canUseFullScreenIntent() },
      action = { a ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) safeSettings(a, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${a.packageName}")))
        else openAppInfo(a)
      }
    ),
    Step(
      key = "appinfo",
      badge = "STEP 7 • ANDROID 14–16 / MIUI",
      title = "Restricted Settings, Pop-ups & Autostart",
      why = "HyperOS/MIUI and newer Android block Finger Control, SMS, and opening apps from background until enabled.",
      howTo = "In App Info: 1) Tap ⋮ -> 'Allow restricted settings'. 2) Open 'Other permissions' -> turn ON 'Display pop-up windows while running in the background'. 3) Turn ON 'Autostart', then press Back.",
      btnText = "Open App Info →",
      isDone = { _ -> sawAppInfo },
      action = { a -> sawAppInfo = true; openAppInfo(a) }
    ),
    Step(
      key = "accessibility",
      badge = "STEP 8 • ZERO-TOUCH AGENT",
      title = "Turn On Finger Screen Control",
      why = "The superpower! Lets Baarish control WhatsApp, Instagram, Gmail, Maps, YouTube & Hotspot without your fingers.",
      howTo = "Tap 'Downloaded apps' (if shown) -> 'Baarish Screen Control' -> turn ON -> Allow -> press Back.",
      btnText = "Enable Finger Control →",
      isDone = { a -> isAccessibilityOn(a) },
      action = { a -> safeSettings(a, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    ),
    Step(
      key = "wake_ai",
      badge = "STEP 9 • FINAL LAUNCH",
      title = "Turn On Wake Word & AI Brain",
      why = "Start listening for 'Rain / Ash / Bro' and connect your fast AI API key.",
      howTo = "Tap 'Activate Wake Word' below to start background wake & add your API key!",
      btnText = "Activate Wake Word →",
      isDone = { a -> sawWakeStep || BaarishService.isRunning },
      action = { a ->
        sawWakeStep = true
        if (ContextCompat.checkSelfPermission(a, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
          a.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("service_enabled", true).apply()
          ContextCompat.startForegroundService(a, Intent(a, BaarishService::class.java).apply { action = BaarishService.ACTION_START })
        }
        a.startActivity(Intent(a, ConnectActivity::class.java))
      }
    )
  )
  private fun showStepDialog(activity: Activity, steps: List<Step>) {
    if (dialog?.isShowing == true) { renderStep(activity, steps); return }
    val d = Dialog(activity, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
    d.setCancelable(false)
    dialog = d
    renderStep(activity, steps)
    try { d.show() } catch (_: Exception) {}
  }

  private fun renderStep(activity: Activity, steps: List<Step>) {
    val d = dialog ?: return
    val idx = currentIdx.coerceIn(0, steps.lastIndex)
    val step = steps[idx]
    val done = step.isDone(activity)
    val completedCount = steps.count { it.isDone(activity) }

    val root = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      setBackgroundColor(Color.parseColor("#030612"))
      setPadding(dp(activity, 20), dp(activity, 28), dp(activity, 20), dp(activity, 20))
    }

    val header = TextView(activity).apply {
      text = "BAARISH PRO SETUP  •  $completedCount/${steps.size} READY"
      textSize = 12f; setTypeface(null, Typeface.BOLD)
      setTextColor(Color.parseColor("#38BDF8"))
    }
    val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
      max = steps.size; progress = idx + 1
      setPadding(0, dp(activity, 8), 0, dp(activity, 14))
    }

    val card = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL
      background = roundedBg("#0F172A", "#38BDF8", 18, activity)
      setPadding(dp(activity, 18), dp(activity, 18), dp(activity, 18), dp(activity, 18))
    }
    val badgeTv = TextView(activity).apply {
      text = "${step.badge}  ${if (done) "✅ DONE" else "⏳ NEEDED"}"
      textSize = 12f; setTypeface(null, Typeface.BOLD)
      setTextColor(Color.parseColor(if (done) "#34D399" else "#F472B6"))
    }
    val titleTv = TextView(activity).apply {
      text = step.title; textSize = 21f; setTypeface(null, Typeface.BOLD)
      setTextColor(Color.WHITE); setPadding(0, dp(activity, 8), 0, dp(activity, 8))
    }
    val whyTv = TextView(activity).apply {
      text = step.why; textSize = 14f; setTextColor(Color.parseColor("#CBD5E1"))
      setPadding(0, 0, 0, dp(activity, 12))
    }
    val howTv = TextView(activity).apply {
      text = "👉 How to do it:\n${step.howTo}"
      textSize = 13.5f; setTextColor(Color.parseColor("#E2E8F0"))
      background = roundedBg("#1E293B", "#334155", 12, activity)
      setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
    }

    val actionBtn = Button(activity).apply {
      text = if (done) "✅ Already Enabled (Tap to Re-open)" else step.btnText
      textSize = 15f; isAllCaps = false; setTypeface(null, Typeface.BOLD)
      setTextColor(Color.WHITE)
      background = roundedBg(if (done) "#065F46" else "#2563EB", "#60A5FA", 12, activity)
      setOnClickListener { awaitingReturn = true; step.action(activity) }
    }
    val btnLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(activity, 14) }
    card.addView(badgeTv); card.addView(titleTv); card.addView(whyTv); card.addView(howTv); card.addView(actionBtn, btnLp)

    val listBox = LinearLayout(activity).apply {
      orientation = LinearLayout.VERTICAL; setPadding(0, dp(activity, 14), 0, dp(activity, 10))
    }
    steps.forEachIndexed { i, s ->
      val ok = s.isDone(activity)
      val row = TextView(activity).apply {
        val mark = when { ok -> "✅"; i == idx -> "👉"; else -> "⭕" }
        text = "$mark  ${i + 1}. ${s.title}"
        textSize = 13f
        setTextColor(Color.parseColor(if (i == idx) "#38BDF8" else if (ok) "#34D399" else "#94A3B8"))
        setPadding(dp(activity, 6), dp(activity, 5), dp(activity, 6), dp(activity, 5))
        setOnClickListener { currentIdx = i; renderStep(activity, steps) }
      }
      listBox.addView(row)
    }
    val scroll = ScrollView(activity).apply { addView(listBox) }
    val scrollLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)

    val navRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val prevBtn = Button(activity).apply {
      text = "← Back"; isAllCaps = false; setTextColor(Color.parseColor("#CBD5E1"))
      background = roundedBg("#1E293B", "#334155", 10, activity)
      isEnabled = idx > 0
      setOnClickListener { if (currentIdx > 0) { currentIdx--; renderStep(activity, steps) } }
    }
    val skipBtn = Button(activity).apply {
      text = "Finish Later"; isAllCaps = false; setTextColor(Color.parseColor("#94A3B8"))
      background = roundedBg("#0F172A", "#334155", 10, activity)
      setOnClickListener {
        activity.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("setup_guide_done", true).apply()
        dismiss()
      }
    }
    val nextBtn = Button(activity).apply {
      text = if (idx == steps.lastIndex) "Finish 🚀" else "Next →"
      isAllCaps = false; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
      background = roundedBg("#DB2777", "#F472B6", 10, activity)
      setOnClickListener {
        if (idx < steps.lastIndex) { currentIdx++; renderStep(activity, steps) }
        else {
          activity.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE).edit().putBoolean("setup_guide_done", true).apply()
          dismiss()
        }
      }
    }
    val bLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(activity, 4), 0, dp(activity, 4), 0) }
    navRow.addView(prevBtn, bLp); navRow.addView(skipBtn, bLp); navRow.addView(nextBtn, bLp)

    root.addView(header); root.addView(bar); root.addView(card); root.addView(scroll, scrollLp); root.addView(navRow)
    d.setContentView(root)
  }

  private fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()
  private fun roundedBg(fillHex: String, strokeHex: String, radiusDp: Int, c: Context) = GradientDrawable().apply {
    setColor(Color.parseColor(fillHex)); setStroke(dp(c, 1), Color.parseColor(strokeHex)); cornerRadius = dp(c, radiusDp).toFloat()
  }
  private fun missingBasicPerms(a: Activity): List<String> {
    val list = mutableListOf(
      Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS,
      Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR,
      Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
      Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.SEND_SMS
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) list.add(Manifest.permission.BLUETOOTH_CONNECT)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) list.add(Manifest.permission.POST_NOTIFICATIONS)
    return list.filter { ContextCompat.checkSelfPermission(a, it) != PackageManager.PERMISSION_GRANTED }
  }

  private fun isAccessibilityOn(a: Activity): Boolean {
    if (BaarishAccessibilityService.instance != null) return true
    val enabled = try { Settings.Secure.getString(a.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "" } catch (_: Exception) { "" }
    return enabled.contains(a.packageName, ignoreCase = true)
  }

  private fun safeSettings(a: Activity, intent: Intent, fallbackAction: String? = null) {
    try { a.startActivity(intent) } catch (_: Exception) {
      if (fallbackAction != null) {
        try { a.startActivity(Intent(fallbackAction)) } catch (_: Exception) { openAppInfo(a) }
      } else openAppInfo(a)
    }
  }

  private fun openAppInfo(a: Activity) {
    try { a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:${a.packageName}") }) }
    catch (_: Exception) {}
  }
}
  
  
  
