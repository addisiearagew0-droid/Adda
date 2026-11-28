package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AssistantPreferencesManager
import com.example.voice.AmharicTtsManager
import com.example.voice.ShakeDetector

class VoiceAssistantForegroundService : Service() {

    private lateinit var prefsManager: AssistantPreferencesManager
    private var ttsManager: AmharicTtsManager? = null
    private var batteryReceiver: BatteryStatusReceiver? = null
    private var shakeDetector: ShakeDetector? = null

    override fun onCreate() {
        super.onCreate()
        prefsManager = AssistantPreferencesManager(this)
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        ttsManager = AmharicTtsManager(this) {}.apply {
            setSpeechRate(prefsManager.getSpeechRate())
        }

        batteryReceiver = BatteryStatusReceiver { message ->
            ttsManager?.setSpeechRate(prefsManager.getSpeechRate())
            ttsManager?.speak(message)
        }.also { receiver ->
            registerReceiver(receiver, BatteryStatusReceiver.createIntentFilter())
        }

        shakeDetector = ShakeDetector(this) {
            if (prefsManager.isShakeToWakeEnabled()) {
                val launchIntent = Intent(this, MainActivity::class.java).apply {
                    action = ACTION_TRIGGER_VOICE
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                }
                startActivity(launchIntent)
            }
        }.also { detector ->
            detector.start()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        shakeDetector?.stop()
        batteryReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
        }
        ttsManager?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val smallIconResId = R.drawable.ic_mic_notification

        val contentIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_VOICE
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            REQ_CONTENT_LISTEN,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenActionIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_TRIGGER_VOICE
            putExtra(EXTRA_FROM_NOTIFICATION_ACTION, true)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        val listenActionPendingIntent = PendingIntent.getActivity(
            this,
            REQ_ACTION_LISTEN,
            listenActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopActionIntent = Intent(this, VoiceAssistantForegroundService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopActionPendingIntent = PendingIntent.getService(
            this,
            REQ_ACTION_STOP,
            stopActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("የድምጽ ረዳት እየሰራ ነው")
            .setContentText("ስልኩን ይወዝውዙ ወይም 'አዳምጥ' የሚለውን ይጫኑ።")
            .setSmallIcon(smallIconResId)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPendingIntent)
            .addAction(
                smallIconResId,
                "አዳምጥ",
                listenActionPendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "አቁም",
                stopActionPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "የድምጽ ረዳት አገልግሎት",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "የድምጽ ረዳቱን በመወዝወዝ ወይም በማሳወቂያ ለመቀስቀስ ያገለግላል።"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "voice_assistant_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_TRIGGER_VOICE = "com.example.voiceassistant.action.TRIGGER_VOICE"
        const val ACTION_STOP_SERVICE = "com.example.voiceassistant.action.STOP_SERVICE"
        const val EXTRA_FROM_NOTIFICATION_ACTION = "extra_from_notification_action"

        private const val REQ_CONTENT_LISTEN = 2001
        private const val REQ_ACTION_LISTEN = 2002
        private const val REQ_ACTION_STOP = 2003
    }
}
