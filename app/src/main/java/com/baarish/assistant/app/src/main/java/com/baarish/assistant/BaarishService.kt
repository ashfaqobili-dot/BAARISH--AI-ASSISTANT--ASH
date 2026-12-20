package com.baarish.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.io.FileOutputStream

class BaarishService : Service(), RecognitionListener {

    companion object {
        const val ACTION_START = "com.baarish.assistant.START"
        const val ACTION_PAUSE = "com.baarish.assistant.PAUSE"
        const val ACTION_RESUME = "com.baarish.assistant.RESUME"
        const val ACTION_STOP = "com.baarish.assistant.STOP"
        private const val CHANNEL_BG = "baarish_bg_channel"
        private const val CHANNEL_WAKE = "baarish_wake_channel"
        private const val NOTIF_BG_ID = 101
        private const val NOTIF_WAKE_ID = 102

        @Volatile
        var isRunning = false
    }

    private var model: Model? = null
    private var speechService: SpeechService? = null
    @Volatile
    private var isWakingUp = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isRunning = false
                stopWakeListening()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                stopWakeListening()
                return START_STICKY
            }
            ACTION_RESUME -> {
                isWakingUp = false
                startWakeListening()
                return START_STICKY
            }
            else -> {
                val notification = buildForegroundNotification("Listening for 'Hey Baarish'...")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_BG_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIF_BG_ID, notification)
                }
                isRunning = true
                isWakingUp = false
                initModelAndListen()
                return START_STICKY
            }
        }
    }

    private fun initModelAndListen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        if (model != null) {
            startWakeListening()
            return
        }

        Thread {
            try {
                val modelDir = File(filesDir, "vosk-model")
                val flagFile = File(modelDir, "model_ready.flag")
                if (!flagFile.exists()) {
                    modelDir.deleteRecursively()
                    copyAssetFolder("model", modelDir)
                    flagFile.createNewFile()
                }
                model = Model(modelDir.absolutePath)
                startWakeListening()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }.start()
    }

    private fun copyAssetFolder(assetPath: String, destDir: File) {
        val list = assets.list(assetPath) ?: return
        if (list.isEmpty()) {
            destDir.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            destDir.mkdirs()
            for (child in list) {
                copyAssetFolder("$assetPath/$child", File(destDir, child))
            }
        }
    }

    @Synchronized
    private fun startWakeListening() {
        val loadedModel = model ?: return
        if (speechService != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return

        try {
            val recognizer = Recognizer(loadedModel, 16000.0f)
            speechService = SpeechService(recognizer, 16000.0f).apply {
                startListening(this@BaarishService)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized
    private fun stopWakeListening() {
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (_: Exception) {
        } finally {
            speechService = null
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        checkWakePhrase(hypothesis, "partial")
    }

    override fun onResult(hypothesis: String?) {
        checkWakePhrase(hypothesis, "text")
    }

    override fun onFinalResult(hypothesis: String?) {
        checkWakePhrase(hypothesis, "text")
    }

    override fun onError(exception: Exception?) {
        stopWakeListening()
        if (isRunning && !isWakingUp) {
            android.os.Handler(mainLooper).postDelayed({ startWakeListening() }, 1000)
        }
    }

    override fun onTimeout() {}

    private fun checkWakePhrase(jsonStr: String?, key: String) {
        if (jsonStr.isNullOrEmpty() || isWakingUp) return
        val text = try {
            JSONObject(jsonStr).optString(key, "").lowercase()
        } catch (_: Exception) {
            ""
        }
        if (text.isEmpty()) return

        val wakeMatches = listOf(
            "hey baarish", "hey barish", "hey parish", "hey varish",
            "hi baarish", "hi barish", "a barish", "hey bareesh",
            "hey boris", "baarish", "barish"
        )

        if (wakeMatches.any { text.contains(it) }) {
            triggerWakeUp()
        }
    }

    private fun triggerWakeUp() {
        isWakingUp = true
        stopWakeListening()

        // Light up black screen
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            val wakeLock = pm.newWakeLock(
                PowerManager.FULL_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "Baarish::WakeLock"
            )
            wakeLock.acquire(5000L)
        } catch (_: Exception) {
        }

        val wakeIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra("WAKE_UP", true)
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, wakeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val fullScreenNotif = NotificationCompat.Builder(this, CHANNEL_WAKE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish is listening")
            .setContentText("Tap if screen did not open")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(pendingIntent, true)
            .setAutoCancel(true)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_WAKE_ID, fullScreenNotif)

        try {
            startActivity(wakeIntent)
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val bgChannel = NotificationChannel(CHANNEL_BG, "Baarish Background Listener", NotificationManager.IMPORTANCE_LOW)
        val wakeChannel = NotificationChannel(CHANNEL_WAKE, "Baarish Wake Alert", NotificationManager.IMPORTANCE_HIGH).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(bgChannel)
        nm.createNotificationChannel(wakeChannel)
    }

    private fun buildForegroundNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_BG)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Baarish AI")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        stopWakeListening()
        model?.close()
        model = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("baarish_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("service_enabled", false)) {
                val svcIntent = Intent(context, BaarishService::class.java).apply {
                    action = BaarishService.ACTION_START
                }
                ContextCompat.startForegroundService(context, svcIntent)
            }
        }
    }
}
